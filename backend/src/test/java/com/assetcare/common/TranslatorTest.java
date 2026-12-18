package com.assetcare.common;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class TranslatorTest {
    private final Translator translator = new Translator();

    @Test
    void translatesWholeMessagesAndOnesWithVaryingParts() {
        assertThat(translator.translate("si", "Asset not found")).isEqualTo("වත්කම හමු නොවිණි");
        assertThat(translator.translate("ta-LK", "Warranty ending soon - AssetCare"))
                .isEqualTo("உத்தரவாதம் விரைவில் முடிகிறது - AssetCare");
        assertThat(translator.translate("si", "Fridge: Maker ends on 2027-01-01")).contains("Fridge", "Maker", "2027-01-01")
                .doesNotContain("ends on");
        assertThat(translator.translate("en", "Asset not found")).isEqualTo("Asset not found");
        assertThat(translator.translate("si", "Something nobody wrote down")).isEqualTo("Something nobody wrote down");
    }
}
