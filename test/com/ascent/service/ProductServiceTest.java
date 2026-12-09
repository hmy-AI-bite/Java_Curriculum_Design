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

    @Test void searchTreatsSpecialCharactersAsLiteralText() throws Exception {
        f.product("normal", 1, 1);
        f.product("100%药", 1, 1);
        assertTrue(f.products.list(new ProductQuery("不存在'--", null)).isEmpty());
        assertEquals(1, f.products.list(new ProductQuery("%", null)).size());
        assertTrue(f.products.list(new ProductQuery("_", null)).isEmpty());
    }

    @Test void fieldSearchKeepsFieldsSeparateAndCombinesWithCategory() throws Exception {
        ProductDTO name = f.products.save(new ProductDTO(0, "Alpha 药", "123", null, "H2O", 1, 1, "西药"));
        ProductDTO cas = f.products.save(new ProductDTO(0, "其他", "ALPHA-2", null, null, 1, 1, "保健药"));
        ProductDTO formula = f.products.save(new ProductDTO(0, "分子", null, null, "ALPHA3", 1, 1, "西药"));
        assertEquals(name.getId(), f.products.list(new ProductQuery(" alpha ", null, " NAME ")).get(0).getId());
        assertEquals(1, f.products.list(new ProductQuery("alpha", null, "name")).size());
        assertEquals(cas.getId(), f.products.list(new ProductQuery("alpha", null, "CAS")).get(0).getId());
        assertEquals(formula.getId(), f.products.list(new ProductQuery("alpha", null, "formula")).get(0).getId());
        assertTrue(f.products.list(new ProductQuery("alpha", "西药", "cas")).isEmpty());
        assertEquals(2, f.products.list(new ProductQuery("alpha", "西药", "all")).size());
        // 未知字段降级为旧三字段匹配；分类不是关键字匹配字段。
        assertEquals(3, f.products.list(new ProductQuery("alpha", null, "unknown")).size());
        assertEquals(3, f.products.list(new ProductQuery("alpha", null)).size());
        assertEquals(3, f.products.list(new ProductQuery(null, null, "formula")).size());
        assertEquals(3, f.products.list(new ProductQuery("  ", null, "cas")).size());
        assertTrue(f.products.list(new ProductQuery("西药", null, "all")).isEmpty());
    }

    @Test void fieldSearchUsesLiteralCaseInsensitiveMatchingAndStableIds() throws Exception {
        ProductDTO first = f.products.save(new ProductDTO(0, "I_%", null, null, null, 1, 1, null));
        f.product("普通", 1, 1);
        assertEquals(first.getId(), f.products.list(new ProductQuery("i_%", null, "name")).get(0).getId());
        assertEquals(1, f.products.list(new ProductQuery("%", null, "name")).size());
        assertTrue(f.products.list(new ProductQuery("%", null, "cas")).isEmpty());
        assertEquals(first.getId(), f.products.list(new ProductQuery("", null, null)).get(0).getId());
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

    @Test void legacyUpdateReturnsTheSpecActuallyKeptInFile() throws Exception {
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
