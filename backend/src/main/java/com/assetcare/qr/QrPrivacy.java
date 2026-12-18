package com.assetcare.qr;

import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class QrPrivacy {
    private final QrCodeRepository codes;

    QrPrivacy(QrCodeRepository codes) {
        this.codes = codes;
    }

    /** A printed label keeps working, but the last owner's public sharing does not carry over. */
    public void makeAllPrivate(UUID assetId) {
        codes.findByAssetIdOrderByCreatedAt(assetId).forEach(code -> code.share(false, List.of(), null));
    }
}
