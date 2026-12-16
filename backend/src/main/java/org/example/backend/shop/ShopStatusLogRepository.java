package org.example.backend.shop;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ShopStatusLogRepository extends JpaRepository<ShopStatusLog, Long> {

    List<ShopStatusLog> findByShopOrderByIdAsc(Shop shop);
}
