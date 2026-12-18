package com.assetcare.repair;

import com.assetcare.asset.VerificationStatus;
import org.springframework.data.jpa.repository.Query;
import com.assetcare.workspace.InvitationStatus;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface ServiceInvitationRepository extends JpaRepository<ServiceInvitation, UUID> {
    List<ServiceInvitation> findByRepairIdOrderByCreatedAtDesc(UUID repairId);

    List<ServiceInvitation> findByProviderEmailAndStatusInOrderByCreatedAtDesc(
            String email, Collection<InvitationStatus> statuses);

    /** Set by an administrator after checking the provider, never by the provider signing up. */
    @Query(value = """
            select coalesce((select case v.status when 'ORGANISATION_VERIFIED' then 'ORGANIZATION_VERIFIED'
                    else 'PROVIDER_IDENTITY_VERIFIED' end
                from service_invitation i join provider_verification v on v.user_id = i.accepted_by_id
                where i.repair_id = :repairId and v.status in ('IDENTITY_VERIFIED', 'ORGANISATION_VERIFIED')
                order by i.created_at desc limit 1), 'OWNER_APPROVED')""", nativeQuery = true)
    String approval(UUID repairId);

    default VerificationStatus approvalLevel(UUID repairId) {
        return VerificationStatus.valueOf(approval(repairId));
    }
}
