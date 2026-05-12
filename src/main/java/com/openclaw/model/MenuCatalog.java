package com.openclaw.model;

import java.util.*;

/**
 * Lite Company furniture catalog — real products scraped from
 * https://lite.in.ua/ua/g121135678-krovati-dvuspalnye-dereva
 *
 * Prices in Ukrainian Hryvnia (UAH). SKUs match the site.
 */
public class MenuCatalog {

    public record MenuItem(String id, String sku, String name, String description,
                           String material, String color, double price, String emoji) {}

    private static final List<MenuItem> DEFAULT_CATALOG = List.of(
        new MenuItem("1",  "LN-006",    "Loft Bed (Ash)",
            "Double bed made from natural ash wood. Modern loft style.",
            "Natural ash", "Natural", 14990, "🛏️"),

        new MenuItem("2",  "Blek-012",  "Monet Bed (Black, carved)",
            "Elegant double bed with ornate wood carving in black finish.",
            "Solid wood", "Black", 31840, "🛏️"),

        new MenuItem("3",  "H-03X",     "Hygge Bed + Nightstand Set (White)",
            "Complete set: double bed and nightstand in white natural wood. Cosy Scandinavian style.",
            "Natural wood", "White", 23340, "🛏️"),

        new MenuItem("4",  "KLH-001",   "Freedom Bed",
            "Double bed from natural solid wood. Clean minimalist design.",
            "Solid wood", "Natural", 16260, "🛏️"),

        new MenuItem("5",  "KLH-001",   "Hygge Bed (Natural)",
            "Double bed in Scandinavian Hygge style from natural wood.",
            "Natural wood", "Natural", 14240, "🛏️"),

        new MenuItem("6",  "H-02LD",    "Loft Bed (Ash, Light)",
            "Double bed from natural ash, loft style, light natural colour.",
            "Natural ash", "Light natural", 15090, "🛏️"),

        new MenuItem("7",  "H-01E",     "Eco Bed (Ash)",
            "Eco-friendly double bed from natural ash wood.",
            "Natural ash", "Natural", 15500, "🛏️"),

        new MenuItem("8",  "Mone-017",  "Monet Bed (White)",
            "Classic double bed with carved details in white colour. Made by manufacturer.",
            "Solid wood", "White", 27290, "🛏️"),

        new MenuItem("9",  "H-02LK",    "Loft Bed (Graphite)",
            "Double bed from natural wood in dark graphite colour. Loft style.",
            "Natural wood", "Graphite", 15590, "🛏️"),

        new MenuItem("10", "KLH-001",   "Hygge Bed (Maple)",
            "Double bed in Hygge style made from maple wood.",
            "Maple", "Natural maple", 16590, "🛏️"),

        new MenuItem("11", "H-01L",     "Hygge Bed (Oak)",
            "Premium double bed in Hygge style from solid oak.",
            "Solid oak", "Natural oak", 25690, "🛏️"),

        new MenuItem("12", "Blek-012",  "Monet Bed (Black, no carving)",
            "Sleek double bed from natural wood in solid black finish.",
            "Solid wood", "Black", 31340, "🛏️")
    );

    private static volatile List<MenuItem> catalog = List.copyOf(DEFAULT_CATALOG);

    public static List<MenuItem> getAll() {
        return catalog;
    }

    public static synchronized void replaceCatalog(List<MenuItem> updatedItems) {
        if (updatedItems == null || updatedItems.isEmpty()) {
            return;
        }
        catalog = List.copyOf(updatedItems);
    }

    public static synchronized void resetToDefault() {
        catalog = List.copyOf(DEFAULT_CATALOG);
    }

    public static Optional<MenuItem> findById(String id) {
        return getAll().stream().filter(m -> m.id().equals(id.trim())).findFirst();
    }

    public static Optional<MenuItem> findBySku(String sku) {
        return getAll().stream().filter(m -> m.sku().equalsIgnoreCase(sku.trim())).findFirst();
    }

    /**
     * Returns the full catalog as a structured text block for injection into the LLM system prompt.
     */
    public static String getCatalogContext() {
        StringBuilder sb = new StringBuilder("LITE COMPANY — FURNITURE CATALOG (Beds)\n");
        sb.append("Prices in Ukrainian Hryvnia (UAH). Free delivery across Ukraine. 12-month warranty.\n\n");
        for (MenuItem item : getAll()) {
            sb.append(String.format(
                "ID: %s | SKU: %s | %s\n  Price: ₴%.0f | Material: %s | Colour: %s\n  %s\n\n",
                item.id(), item.sku(), item.name(),
                item.price(), item.material(), item.color(), item.description()
            ));
        }
        return sb.toString();
    }


}
