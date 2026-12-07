package com.ascent.common.dto;

import java.io.Serializable;

/** 服务端购物车行；商品删除后 product 为 null，数量保留以便移除。 */
public final class CartLineDTO implements Serializable {
    private static final long serialVersionUID = 1L;
    private final long productId;
    private final int quantity;
    private final ProductDTO product;

    public CartLineDTO(long productId, int quantity, ProductDTO product) {
        this.productId = productId;
        this.quantity = quantity;
        this.product = product;
    }
    public long getProductId() { return productId; }
    public int getQuantity() { return quantity; }
    public ProductDTO getProduct() { return product; }
}
