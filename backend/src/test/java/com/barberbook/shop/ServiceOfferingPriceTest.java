package com.barberbook.shop;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** priceRupees() reads the number out of the display text, for "from Rs 250" on the shop cards. */
class ServiceOfferingPriceTest {

    private static Integer price(String display) {
        return ServiceOffering.create(1, "Haircut", 30, display).priceRupees();
    }

    @Test
    void readsTheFirstNumber() {
        assertThat(price("Rs 300")).isEqualTo(300);
        assertThat(price("₹450")).isEqualTo(450);
        assertThat(price("Rs 300 - 500")).isEqualTo(300);
    }

    @Test
    void ignoresThousandsSeparators() {
        assertThat(price("Rs 4,500")).isEqualTo(4500);
    }

    @Test
    void noNumberMeansNoPrice() {
        assertThat(price("Ask in shop")).isNull();
    }
}
