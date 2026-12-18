package com.assetcare.auth;

import com.assetcare.audit.AuditLog;
import com.assetcare.audit.AuditLogRepository;
import com.assetcare.common.Errors;
import com.assetcare.common.Tokens;
import com.assetcare.mail.MailService;
import com.assetcare.security.AuthUser;
import com.assetcare.user.User;
import com.assetcare.user.UserRepository;
import com.assetcare.user.UserStatus;
import com.assetcare.workspace.MemberRole;
import com.assetcare.workspace.Workspace;
import com.assetcare.workspace.WorkspaceMember;
import com.assetcare.workspace.WorkspaceMemberRepository;
import com.assetcare.workspace.WorkspaceRepository;
import com.assetcare.workspace.WorkspaceType;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/*
 * login and refresh are deliberately not @Transactional: the audit entry and the
 * session revocation must survive the exception that rejects the request.
 */
@Service
class AuthService {
    record Client(String ipAddress, String userAgent) {}

    record Issued(String accessToken, String refreshToken) {}

    static final Duration SESSION_LIFETIME = Duration.ofDays(30);

    private final UserRepository users;
    private final SessionRepository sessions;
    private final AuthTokenRepository tokens;
    private final WorkspaceRepository workspaces;
    private final WorkspaceMemberRepository members;
    private final AuditLogRepository audit;
    private final MailService mail;
    private final PasswordEncoder passwords;
    private final JwtEncoder jwt;
    private final TransactionTemplate transaction;
    private final LoginThrottle throttle;
    private final Mfa mfa;
    /** Verified against when the email is unknown, so both paths take as long. */
    private final String dummyHash;

    AuthService(UserRepository users, SessionRepository sessions, AuthTokenRepository tokens,
            WorkspaceRepository workspaces, WorkspaceMemberRepository members, AuditLogRepository audit,
            MailService mail, PasswordEncoder passwords, JwtEncoder jwt, TransactionTemplate transaction,
            LoginThrottle throttle, Mfa mfa) {
        this.mfa = mfa;
        this.users = users;
        this.sessions = sessions;
        this.tokens = tokens;
        this.workspaces = workspaces;
        this.members = members;
        this.audit = audit;
        this.mail = mail;
        this.passwords = passwords;
        this.jwt = jwt;
        this.transaction = transaction;
        this.throttle = throttle;
        this.dummyHash = passwords.encode(Tokens.random());
    }

    /** Answers the same way whether or not the email is taken. */
    void register(String email, String password, String displayName) {
        var passwordHash = passwords.encode(password);
        var existing = users.findByEmail(email);
        if (existing.isPresent()) {
            if (!existing.get().isEmailVerified()) sendVerification(existing.get());
            else mail.send(email, "You already have an AssetCare account",
                    "Someone tried to register with your email. If it was you, sign in or reset your password.");
            return;
        }
        User user;
        try {
            user = transaction.execute(status -> {
                var created = users.saveAndFlush(new User(email, displayName, passwordHash));
                var personal = workspaces.save(new Workspace("Personal", WorkspaceType.PERSONAL));
                members.save(new WorkspaceMember(personal.getId(), created.getId(), MemberRole.OWNER));
                audit.save(AuditLog.of("user.registered", created.getId()));
                return created;
            });
        } catch (DataIntegrityViolationException e) {
            return; // Registered by a concurrent request.
        }
        sendVerification(user);
    }

    void resendVerification(String email) {
        users.findByEmail(email).filter(u -> !u.isEmailVerified()).ifPresent(this::sendVerification);
    }

    @Transactional
    public void verifyEmail(String token) {
        users.findById(consume(token, TokenPurpose.VERIFY_EMAIL)).orElseThrow().markEmailVerified();
    }

    Issued login(String email, String password, String code, Client client) {
        throttle.check(email);
        var user = users.findByEmail(email).orElse(null);
        var matches = passwords.matches(password, user == null ? dummyHash : user.getPasswordHash());
        if (user == null || !matches || user.getStatus() != UserStatus.ACTIVE) {
            throttle.failed(email);
            audit.save(AuditLog.of("auth.login_failed", user == null ? null : user.getId()).ip(client.ipAddress()));
            throw Errors.unauthorized("Incorrect email or password");
        }
        if (!user.isEmailVerified()) throw Errors.unauthorized("Verify your email before signing in");
        if (mfa.enabled(user.getId())) {
            // Only someone who has the password learns that a code is needed.
            if (code == null || code.isBlank()) throw Errors.unauthorized("Enter your authenticator code");
            if (!mfa.accept(user.getId(), code)) {
                throttle.failed(email);
                audit.save(AuditLog.of("auth.mfa_failed", user.getId()).ip(client.ipAddress()));
                throw Errors.unauthorized("That code is not right");
            }
        }
        throttle.succeeded(email);

        var refreshToken = Tokens.random();
        var session = sessions.save(new Session(user.getId(), Tokens.hash(refreshToken),
                Instant.now().plus(SESSION_LIFETIME), client.userAgent(), client.ipAddress()));
        audit.save(AuditLog.of("auth.login", user.getId()).ip(client.ipAddress()));
        return issue(user.getId(), session.getId(), refreshToken);
    }

    /** Each refresh token works once. Reuse of a spent one ends the session. */
    Issued refresh(String presented, Client client) {
        if (presented == null) throw Errors.unauthorized("Sign in again");
        var hash = Tokens.hash(presented);
        var session = sessions.findUsable(hash, UserStatus.ACTIVE);
        if (session.isPresent()) {
            var next = Tokens.random();
            if (sessions.rotate(session.get().getId(), hash, Tokens.hash(next)) == 1) {
                return issue(session.get().getUserId(), session.get().getId(), next);
            }
        } else {
            sessions.findByPreviousTokenHashAndRevokedAtIsNull(hash).ifPresent(reused -> {
                sessions.revoke(reused.getId(), reused.getUserId());
                audit.save(AuditLog.of("auth.refresh_reuse", reused.getUserId())
                        .target(reused.getId()).ip(client.ipAddress()));
            });
        }
        throw Errors.unauthorized("Sign in again");
    }

    void forgotPassword(String email) {
        users.findByEmail(email).ifPresent(user -> {
            var token = issueToken(user.getId(), TokenPurpose.RESET_PASSWORD, Duration.ofHours(1));
            mail.send(user.getEmail(), "Reset your AssetCare password",
                    "This link works once and expires in 1 hour:\n" + mail.link("reset-password", token));
        });
    }

    @Transactional
    public void resetPassword(String token, String password) {
        var userId = consume(token, TokenPurpose.RESET_PASSWORD);
        var user = users.findById(userId).orElseThrow();
        user.changePasswordHash(passwords.encode(password));
        // Receiving the link also proves control of the address.
        user.markEmailVerified();
        users.saveAndFlush(user);
        sessions.revokeAll(userId);
        audit.save(AuditLog.of("auth.password_reset", userId));
    }

    @Transactional
    public void changePassword(AuthUser auth, String current, String next) {
        var user = users.findById(auth.id()).orElseThrow();
        if (!passwords.matches(current, user.getPasswordHash())) {
            throw Errors.badRequest("Current password is incorrect");
        }
        user.changePasswordHash(passwords.encode(next));
        users.saveAndFlush(user);
        sessions.revokeAllExcept(auth.id(), auth.sessionId());
        audit.save(AuditLog.of("auth.password_changed", auth.id()));
    }

    void revokeSession(UUID userId, UUID sessionId) {
        if (sessions.revoke(sessionId, userId) == 0) throw Errors.notFound("Session not found");
    }

    private Issued issue(UUID userId, UUID sessionId, String refreshToken) {
        var now = Instant.now();
        var claims = JwtClaimsSet.builder()
                .subject(userId.toString())
                .claim("sid", sessionId.toString())
                .issuedAt(now)
                .expiresAt(now.plus(Duration.ofMinutes(15)))
                .build();
        var header = JwsHeader.with(MacAlgorithm.HS256).build();
        var accessToken = jwt.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
        return new Issued(accessToken, refreshToken);
    }

    private void sendVerification(User user) {
        var token = issueToken(user.getId(), TokenPurpose.VERIFY_EMAIL, Duration.ofHours(24));
        mail.send(user.getEmail(), "Verify your AssetCare email",
                "Confirm your email within 24 hours:\n" + mail.link("verify-email", token));
    }

    /** Issuing a new token retires earlier unused ones for the same purpose. */
    private String issueToken(UUID userId, TokenPurpose purpose, Duration lifetime) {
        var token = Tokens.random();
        transaction.executeWithoutResult(status -> {
            tokens.retire(userId, purpose);
            tokens.save(new AuthToken(userId, purpose, Tokens.hash(token), Instant.now().plus(lifetime)));
        });
        return token;
    }

    private UUID consume(String token, TokenPurpose purpose) {
        var hash = Tokens.hash(token);
        if (tokens.consume(hash, purpose) != 1) throw Errors.badRequest("This link is invalid or has expired");
        return tokens.findByTokenHash(hash).orElseThrow().getUserId();
    }
}
