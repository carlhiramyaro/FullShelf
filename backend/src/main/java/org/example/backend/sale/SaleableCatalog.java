package org.example.backend.sale;

import org.example.backend.shop.CurrentShop;
import org.example.backend.stock.StockBalanceService;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * The product tiles for a sales screen: every active product of the caller's
 * shop with its ledger balance. One place so the staff screen and the owner's
 * Sell page can't drift apart on what a tile shows.
 */
@Component
public class SaleableCatalog {

    private final SaleService saleService;
    private final StockBalanceService stockBalanceService;
    private final CurrentShop currentShop;

    public SaleableCatalog(SaleService saleService, StockBalanceService stockBalanceService,
                            CurrentShop currentShop) {
        this.saleService = saleService;
        this.stockBalanceService = stockBalanceService;
        this.currentShop = currentShop;
    }

    public List<SaleController.SaleableProductResponse> list() {
        // One grouped query for the whole shop, not one balance per tile.
        Map<Long, BigDecimal> balances = stockBalanceService.currentBalances(currentShop.get());
        return saleService.listSaleableProducts().stream()
                .map(p -> SaleController.SaleableProductResponse.from(p, balances.getOrDefault(p.getId(), BigDecimal.ZERO)))
                .toList();
    }
}
