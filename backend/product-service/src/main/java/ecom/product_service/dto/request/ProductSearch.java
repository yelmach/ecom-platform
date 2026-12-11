package ecom.product_service.dto.request;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import ecom.product_service.exception.BadRequestException;
import ecom.product_service.model.ProductCategory;

public record ProductSearch(PageRequest pageable, String titlePattern, ProductCategory category,
        Double minPrice, Double maxPrice) {

    private static final Pattern WHITESPACE = Pattern.compile("[\\s\\p{Z}]+", Pattern.UNICODE_CHARACTER_CLASS);

    public static ProductSearch fromParameters(String page, String size, String q, String category,
            String minPrice, String maxPrice, String sort) {
        int pageNumber = parseInt(page, "page", 0, 0, Integer.MAX_VALUE);
        int pageSize = parseInt(size, "size", 20, 1, 100);
        BigDecimal min = parsePrice(minPrice, "minPrice");
        BigDecimal max = parsePrice(maxPrice, "maxPrice");
        if (min != null && max != null && min.compareTo(max) > 0) {
            throw new BadRequestException("minPrice must be less than or equal to maxPrice");
        }

        return new ProductSearch(PageRequest.of(pageNumber, pageSize, parseSort(sort)), titlePattern(q),
                parseCategory(category), min == null ? null : min.doubleValue(),
                max == null ? null : max.doubleValue());
    }

    private static int parseInt(String value, String field, int defaultValue, int minimum, int maximum) {
        if (value == null) {
            return defaultValue;
        }
        try {
            int number = Integer.parseInt(value);
            if (number >= minimum && number <= maximum) {
                return number;
            }
        } catch (NumberFormatException ex) {
            throw new BadRequestException(field + " must be a valid number between " + minimum + " and " + maximum);
        }
        throw new BadRequestException(field + " must be a whole number between " + minimum + " and " + maximum);
    }

    private static BigDecimal parsePrice(String value, String field) {
        if (value == null) {
            return null;
        }
        try {
            BigDecimal price = new BigDecimal(value);
            double storedValue = price.doubleValue();
            if (price.signum() >= 0 && Double.isFinite(storedValue)
                    && (price.signum() == 0 || storedValue > 0)) {
                return price;
            }
        } catch (NumberFormatException ex) {
            throw new BadRequestException("Enter a non-negative valid price");
        }
        throw new BadRequestException(field + " must be a finite non-negative price");
    }

    private static ProductCategory parseCategory(String category) {
        if (category == null) {
            return null;
        }
        try {
            return ProductCategory.fromId(category);
        } catch (IllegalArgumentException ex) {
            throw new BadRequestException("Unknown product category");
        }
    }

    private static Sort parseSort(String sort) {
        return switch (sort == null ? "newest" : sort) {
            case "newest" -> Sort.by(Sort.Order.desc("createdAt"), Sort.Order.asc("id"));
            case "priceAsc" -> Sort.by(Sort.Direction.ASC, "price", "id");
            case "priceDesc" -> Sort.by(Sort.Direction.DESC, "price", "id");
            default -> throw new BadRequestException("sort must be newest, priceAsc, or priceDesc");
        };
    }

    private static String titlePattern(String q) {
        if (q == null) {
            return null;
        }
        if (q.indexOf('\0') >= 0) {
            throw new BadRequestException("q contains an invalid character");
        }
        String phrase = Arrays.stream(WHITESPACE.split(q))
                .filter(word -> !word.isEmpty())
                .map(Pattern::quote)
                .collect(Collectors.joining(WHITESPACE.pattern()));
        return phrase.isEmpty() ? null : "(?<![\\p{L}\\p{M}\\p{N}_])" + phrase;
    }
}
