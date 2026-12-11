package ecom.product_service.model;

import java.util.Arrays;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

public enum ProductCategory {
    PHONES("phones", "Phones"),
    TABLETS("tablets", "Tablets"),
    LAPTOPS("laptops", "Laptops"),
    DESKTOP_PCS("desktop-pcs", "Desktop PCs"),
    MONITORS("monitors", "Monitors"),
    KEYBOARDS("keyboards", "Keyboards"),
    MOUSE("mouse", "Mouse"),
    AUDIO("audio", "Audio"),
    STORAGE("storage", "Storage"),
    NETWORKING("networking", "Networking"),
    ACCESSORIES("accessories", "Accessories");

    private final String id;
    private final String label;

    ProductCategory(String id, String label) {
        this.id = id;
        this.label = label;
    }

    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static ProductCategory fromId(String id) {
        return Arrays.stream(values())
                .filter(category -> category.id.equals(id))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown product category"));
    }

    @JsonValue
    public String id() {
        return id;
    }

    public String label() {
        return label;
    }
}
