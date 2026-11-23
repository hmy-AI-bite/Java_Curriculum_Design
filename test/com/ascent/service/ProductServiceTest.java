package com.ascent.service;

import com.ascent.BackendFixture;
import com.ascent.common.AppException;
import com.ascent.common.ErrorCode;
import com.ascent.common.dto.ProductDTO;
import com.ascent.common.dto.ProductQuery;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class ProductServiceTest {
    @TempDir Path temp;
    private BackendFixture f;

    @BeforeEach void setUp() throws Exception {
        f = new BackendFixture(temp);
    }

    @Test void filtersByKeywordAndCategory() throws Exception {
        ProductDTO aspirin = f.product("阿司匹林", 1250, 10);
        f.products.save(new ProductDTO(0, "维生素", "abc", null, "C6", 100, 3, "保健药"));
        assertEquals(2, f.products.list(null).size());
        assertEquals(2, f.products.list(new ProductQuery("  ", null)).size());
        assertEquals(aspirin.getId(), f.products.list(new ProductQuery("阿司", " 西药 ")).get(0).getId());
        assertEquals(1, f.products.list(new ProductQuery("50-78", null)).size());
        assertEquals(1, f.products.list(new ProductQuery("c9h8", null)).size());
        assertTrue(f.products.list(new ProductQuery("阿司", "保健药")).isEmpty());
    }

    @Test void searchTreatsSqlAndWildcardsAsLiteralText() throws Exception {
        f.product("normal", 1, 1);
        f.product("100%药", 1, 1);
        assertTrue(f.products.list(new ProductQuery("' OR 1=1 --", null)).isEmpty());
        assertEquals(1, f.products.list(new ProductQuery("%", null)).size());
        assertTrue(f.products.list(new ProductQuery("_", null)).isEmpty());
    }

    @Test void savesUpdatesAndDeletesPersistently() throws Exception {
        ProductDTO p = f.product("  原名  ", 150, 5);
        assertTrue(p.getId() > 0);
        assertEquals("原名", f.products.get(p.getId()).getName());
        f.products.save(new ProductDTO(p.getId(), "新名", null, null, null, 299, 8, " 分类 "));
        ProductDTO updated = f.products.get(p.getId());
        assertEquals("新名", updated.getName());
        assertEquals(299, updated.getPriceCents());
        assertEquals(8, updated.getStock());
        assertEquals("分类", updated.getCategory());
        assertTrue(f.products.delete(p.getId()));
        assertEquals(ErrorCode.NOT_FOUND, assertThrows(AppException.class,
                () -> f.products.get(p.getId())).getCode());
    }

    @Test void rejectsInvalidProductValues() {
        ProductDTO[] invalid = {
                null, new ProductDTO(-1, "药", null, null, null, 1, 1, null),
                new ProductDTO(0, " ", null, null, null, 1, 1, null),
                new ProductDTO(0, null, null, null, null, 1, 1, null),
                new ProductDTO(0, "药", null, null, null, -1, 1, null),
                new ProductDTO(0, "药", null, null, null, 1, -1, null)
        };
        for (ProductDTO p : invalid) {
            assertEquals(ErrorCode.VALIDATION, assertThrows(AppException.class, () -> f.products.save(p)).getCode());
        }
    }

    @Test void legacyUpdateReturnsTheSpecActuallyKeptInDatabase() throws Exception {
        ProductDTO created = f.products.save(new ProductDTO(0, "旧接口商品", null, null, null,
                100, 10, "西药", "280g"));
        // 旧客户端使用八参数构造器，不知道新增的 spec 字段。
        ProductDTO response = f.products.save(new ProductDTO(created.getId(), "已更新", null, null, null,
                200, 8, "西药"));
        assertEquals("280g", response.getSpec());
        assertEquals(response.getSpec(), f.products.get(created.getId()).getSpec());
    }

    @Test void absentAndInvalidIdsHaveDistinctErrors() throws Exception {
        assertEquals(ErrorCode.VALIDATION, assertThrows(AppException.class, () -> f.products.get(0)).getCode());
        assertEquals(ErrorCode.VALIDATION, assertThrows(AppException.class, () -> f.products.delete(-1)).getCode());
        assertEquals(ErrorCode.NOT_FOUND, assertThrows(AppException.class, () -> f.products.delete(999)).getCode());
        assertEquals(ErrorCode.NOT_FOUND, assertThrows(AppException.class, () -> f.products.save(
                new ProductDTO(999, "药", null, null, null, 1, 1, null))).getCode());
        assertTrue(f.products.list(null).isEmpty());
    }
}
