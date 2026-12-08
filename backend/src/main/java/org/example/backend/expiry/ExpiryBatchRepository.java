package org.example.backend.expiry;

import org.example.backend.shop.Shop;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ExpiryBatchRepository extends JpaRepository<ExpiryBatch, Long> {

    Optional<ExpiryBatch> findByIdAndShopAndRemovedAtIsNull(Long id, Shop shop);

    // Removed ones too: a delivery that ever had a date still counts as dated.
    @Query("select b from ExpiryBatch b join fetch b.product left join fetch b.movement where b.shop = :shop")
    List<ExpiryBatch> findAllForShop(@Param("shop") Shop shop);
}
