package com.assetcare.user;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "users")
public class User {
    @Id @GeneratedValue(strategy = GenerationType.UUID) private UUID id;
    private String email;
    private String passwordHash;
    private Instant emailVerifiedAt;

    @Enumerated(EnumType.STRING) @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    private UserStatus status = UserStatus.ACTIVE;

    private String displayName;
    private String language = "en";

    @JdbcTypeCode(SqlTypes.CHAR) @Column(length = 3)
    private String currency = "LKR";

    private String timeZone = "Asia/Colombo";
    private String dateFormat = "AUTO";
    private String units = "METRIC";
    private String theme = "SYSTEM";
    private boolean largeText;
    private boolean reducedMotion;
    private UUID defaultWorkspaceId;
    private String homeLayout;
    @CreationTimestamp private Instant createdAt;
    @UpdateTimestamp private Instant updatedAt;

    protected User() {}

    public User(String email, String displayName, String passwordHash) {
        this.email = email;
        this.displayName = displayName;
        this.passwordHash = passwordHash;
    }

    public UUID getId() { return id; }
    public String getEmail() { return email; }
    public String getPasswordHash() { return passwordHash; }
    public UserStatus getStatus() { return status; }
    public String getDisplayName() { return displayName; }
    public String getLanguage() { return language; }
    public String getCurrency() { return currency; }
    public String getTimeZone() { return timeZone; }
    public String getDateFormat() { return dateFormat; }
    public String getUnits() { return units; }
    public String getTheme() { return theme; }
    public boolean isLargeText() { return largeText; }
    public boolean isReducedMotion() { return reducedMotion; }
    public UUID getDefaultWorkspaceId() { return defaultWorkspaceId; }

    public String getHomeLayout() { return homeLayout; }

    public void arrangeHome(String layout) {
        if (layout != null) homeLayout = layout;
    }

    /** Null leaves a preference unchanged. */
    public void updateDisplay(String dateFormat, String units, String theme, Boolean largeText,
            Boolean reducedMotion, UUID defaultWorkspaceId) {
        if (dateFormat != null) this.dateFormat = dateFormat;
        if (units != null) this.units = units;
        if (theme != null) this.theme = theme;
        if (largeText != null) this.largeText = largeText;
        if (reducedMotion != null) this.reducedMotion = reducedMotion;
        if (defaultWorkspaceId != null) this.defaultWorkspaceId = defaultWorkspaceId;
    }

    public Instant getCreatedAt() { return createdAt; }
    public boolean isEmailVerified() { return emailVerifiedAt != null; }

    public void markEmailVerified() {
        if (emailVerifiedAt == null) emailVerifiedAt = Instant.now();
    }

    public void changePasswordHash(String hash) { passwordHash = hash; }

    /** Null leaves a preference unchanged. */
    public void updateProfile(String displayName, String language, String currency, String timeZone) {
        if (displayName != null) this.displayName = displayName;
        if (language != null) this.language = language;
        if (currency != null) this.currency = currency;
        if (timeZone != null) this.timeZone = timeZone;
    }
}
