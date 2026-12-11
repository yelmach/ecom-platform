package ecom.product_service.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Sort;

import ecom.product_service.dto.request.ProductSearch;

class ProductSearchTest {
    @Test
    void matchesCaseInsensitiveWordPrefixesAndAdjacentPhrases() {
        Pattern search = searchFor("  mechanical   key ");
        assertTrue(search.matcher("Wireless Mechanical Keyboard").find());
        assertTrue(search.matcher("Ultra-Mechanical\u00a0Keyboard").find());
        assertFalse(search.matcher("Electromechanical Keyboard").find());
        assertFalse(search.matcher("Mechanical Gaming Keyboard").find());
        assertFalse(search.matcher("Keyboard Mechanical").find());
    }

    @Test
    void treatsPunctuationAsLiteralText() {
        assertTrue(searchFor("USB (C+").matcher("USB (C+) Adapter").find());
        assertFalse(searchFor("USB (C+").matcher("USB C Adapter").find());
        assertFalse(searchFor(".*").matcher("Keyboard").find());
    }

    @Test
    void breaksSortTiesById() {
        assertEquals(Sort.by(Sort.Order.desc("createdAt"), Sort.Order.asc("id")), sortFor(null));
        assertEquals(Sort.by(Sort.Direction.ASC, "price", "id"), sortFor("priceAsc"));
        assertEquals(Sort.by(Sort.Direction.DESC, "price", "id"), sortFor("priceDesc"));
    }

    private Pattern searchFor(String text) {
        var search = ProductSearch.fromParameters(null, null, text, null, null, null, null);
        return Pattern.compile(search.titlePattern(), Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    }

    private Sort sortFor(String sort) {
        return ProductSearch.fromParameters(null, null, null, null, null, null, sort).pageable().getSort();
    }
}
