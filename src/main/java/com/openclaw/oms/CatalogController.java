package com.openclaw.oms;

import com.openclaw.model.MenuCatalog;
import com.openclaw.service.scheduling.CatalogRefreshService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/catalog")
public class CatalogController {

    private final CatalogRefreshService refreshService;

    public CatalogController(CatalogRefreshService refreshService) {
        this.refreshService = refreshService;
    }

    @PostMapping("/refresh")
    public List<MenuCatalog.MenuItem> refresh() {

        refreshService.refreshCatalog();
        return MenuCatalog.getAll();
    }

    @GetMapping
    public List<MenuCatalog.MenuItem>  getCatalog() {
        return MenuCatalog.getAll();
    }
}