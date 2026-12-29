package com.foodfenzy.catalog;

import org.springframework.data.jpa.repository.*;

public interface ProductRepository
    extends JpaRepository<Product, Long>, JpaSpecificationExecutor<Product> {}
