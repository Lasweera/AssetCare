package com.assetcare.asset;

import com.assetcare.common.Text;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Body for registering an asset and for replacing its details. */
public record AssetDetails(
        @NotBlank @Size(max = 160) String name,
        @Size(max = 4000) String description,
        UUID categoryId,
        @Size(max = 120) String brand,
        @Size(max = 120) String manufacturer,
        @Size(max = 120) String model,
        @Size(max = 120) String serialNumber,
        @Size(max = 120) String sku,
        AssetStatus status,
        AssetCondition condition,
        @Size(max = 20) List<@NotBlank @Size(max = 40) String> tags,
        @Size(max = 30) Map<@NotBlank @Size(max = 60) String, @NotBlank @Size(max = 500) String> customFields,
        /** Required when replacing: the version the caller last read. */
        Integer version,
        @Size(max = 120) String barcode,
        @Size(max = 120) String externalProductId,
        /** A finer description of condition in the owner's own words. */
        @Size(max = 60) String conditionLabel) {
    public AssetDetails {
        barcode = Text.clean(barcode);
        externalProductId = Text.clean(externalProductId);
        conditionLabel = Text.clean(conditionLabel);
        name = Text.clean(name);
        description = Text.clean(description);
        brand = Text.clean(brand);
        manufacturer = Text.clean(manufacturer);
        model = Text.clean(model);
        serialNumber = Text.clean(serialNumber);
        sku = Text.clean(sku);
    }
}
