package com.openclaw.service.scheduling;

import com.openclaw.model.MenuCatalog;
import com.openclaw.model.MenuCatalog.MenuItem;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class CatalogRefreshService {

    private static final Logger log = LoggerFactory.getLogger(CatalogRefreshService.class);
    private static final Pattern PRICE_PATTERN = Pattern.compile("(\\d[\\d\\s.,]*)");

    @Value("${catalog.scrape.url:https://lite.in.ua/ua/g121135678-krovati-dvuspalnye-dereva}")
    private String catalogUrl;

    @Value("${catalog.scrape.enabled:false}")
    private boolean enabled;

    public record ScrapedItem(String name, BigDecimal price, String url) {}

    @Scheduled(cron = "0 0 3 * * *")
    public void refreshCatalog() {
        if (!enabled) {
            log.info("Catalog scrape disabled (catalog.scrape.enabled=false). Using in-memory MenuCatalog ({} chars)",
                    MenuCatalog.getCatalogContext().length());
            return;
        }
        try {
            List<ScrapedItem> items = scrape();
            List<MenuItem> refreshedCatalog = toMenuItems(items);
            MenuCatalog.replaceCatalog(refreshedCatalog);
            log.info("Catalog scrape OK: {} items from {}", refreshedCatalog.size(), catalogUrl);
        } catch (Exception e) {
            log.warn("Catalog scrape failed ({}): {} — keeping existing catalog", catalogUrl, e.getMessage(), e);
        }
    }

    public List<ScrapedItem> scrape() throws IOException {
        return parseDocument(fetchDocument());
    }

    protected Document fetchDocument() throws IOException {
        return Jsoup.connect(catalogUrl)
                .userAgent("Mozilla/5.0 (compatible; LiteOMS/1.0)")
                .timeout(15_000)
                .get();
    }

    List<ScrapedItem> parseDocument(Document doc) {
        Elements products = doc.select(
                "div[data-qaid=product_block], " +
                "div.product-card, " +
                "li.product, " +
                "div.x-product-card, " +
                "div[class*=product-card], " +
                "article[class*=product], " +
                "div[class*=product], " +
                "li[class*=product]");

        if (products.isEmpty()) {
            throw new IllegalStateException("No product cards matched the configured selectors");
        }

        Map<String, ScrapedItem> unique = new LinkedHashMap<>();
        for (Element p : products) {
            String name = normalizeText(firstNonEmpty(
                    p.select("[data-qaid=product_name], .product-name, .x-product-card-description__name, [itemprop=name], h2, h3, a.product-link, a[title]").text(),
                    p.select("a[title]").attr("title"),
                    p.select("img[alt]").attr("alt")));

            String priceText = firstNonEmpty(
                    p.select("[data-qaid=product_price], .price, .product-price, .x-product-card-description__price-new, [itemprop=price], [class*=price], [class*=amount]").text(),
                    p.select("meta[itemprop=price]").attr("content"),
                    p.text());

            String url = firstNonEmpty(
                    p.select("a[href]").attr("abs:href"),
                    p.select("a[href]").attr("href"));

            BigDecimal price = parsePrice(priceText);

            if (!name.isBlank() && price.compareTo(BigDecimal.ZERO) > 0) {
                unique.putIfAbsent(name.toLowerCase(Locale.ROOT), new ScrapedItem(name, price, url));
            }
        }

        if (unique.isEmpty()) {
            throw new IllegalStateException("No catalog items with both name and price were parsed");
        }
        return new ArrayList<>(unique.values());
    }

    private String normalizeText(String value) {
        return value == null ? "" : value.replace('\u00A0', ' ').replaceAll("\\s+", " ").trim();
    }

    private List<MenuItem> toMenuItems(List<ScrapedItem> items) {
        List<MenuItem> mapped = new ArrayList<>();
        for (int i = 0; i < items.size(); i++) {
            ScrapedItem item = items.get(i);
            mapped.add(new MenuItem(
                    String.valueOf(i + 1),
                    deriveSku(item, i + 1),
                    item.name(),
                    "Scraped from lite.in.ua catalogue.",
                    "Solid wood",
                    "See stain options",
                    item.price().doubleValue(),
                    "🛏️"));
        }
        return mapped;
    }

    private BigDecimal parsePrice(String rawPrice) {
        if (rawPrice == null) {
            return BigDecimal.ZERO;
        }

        String normalized = rawPrice.replace('\u00A0', ' ').replace("грн.", "").replace("грн", "");
        Matcher matcher = PRICE_PATTERN.matcher(normalized);
        if (!matcher.find()) {
            return BigDecimal.ZERO;
        }

        String digits = matcher.group(1).replace(" ", "").replace(",", ".");
        if (digits.chars().filter(ch -> ch == '.').count() > 1) {
            digits = digits.replace(".", "");
        }

        try {
            return new BigDecimal(digits).setScale(0, RoundingMode.HALF_UP);
        } catch (NumberFormatException ex) {
            return BigDecimal.ZERO;
        }
    }

    private String deriveSku(ScrapedItem item, int index) {
        String url = item.url();
        if (url != null && !url.isBlank()) {
            String slug = url.substring(url.lastIndexOf('/') + 1).replaceAll("[^A-Za-z0-9-]", "");
            if (!slug.isBlank()) {
                return slug.toUpperCase(Locale.ROOT);
            }
        }
        return String.format("LITE-%03d", index);
    }

    private static String firstNonEmpty(String... vals) {
        for (String v : vals) if (v != null && !v.isBlank()) return v;
        return "";
    }
}
