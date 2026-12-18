package com.assetcare.repair;

import com.assetcare.workspace.InvitationStatus;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface ServiceInvitationRepository extends JpaRepository<ServiceInvitation, UUID> {
    List<ServiceInvitation> findByRepairIdOrderByCreatedAtDesc(UUID repairId);

    List<ServiceInvitation> findByProviderEmailAndStatusInOrderByCreatedAtDesc(
            String email, Collection<InvitationStatus> statuses);
}
