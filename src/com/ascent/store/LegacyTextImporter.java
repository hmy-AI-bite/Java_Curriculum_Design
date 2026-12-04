package com.ascent.store;

import com.ascent.common.AppException;
import com.ascent.common.Role;
import com.ascent.common.dto.ProductDTO;
import com.ascent.dao.UserRecord;
import com.ascent.service.PasswordUtil;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 首次启动导入原课程项目的 UTF-8 文本；整批成功才保存，不修改输入文件。 */
public final class LegacyTextImporter {
    private final FileStore store;
    private final Path products;
    private final Path users;
    public LegacyTextImporter(FileStore store, Path products, Path users) {
        this.store = store; this.products = products; this.users = users;
    }
    public void importIfNeeded() throws IOException, AppException {
        // 导入标记随快照持久化；删除全部商品后再次启动也不会复活旧数据。
        if (store.read(StoreState::isLegacyImported)) return;
        store.transact(state -> {
            if (state.isLegacyImported()) return null;
            if (state.getUsers().isEmpty()) importUsers(state);
            if (state.getProducts().isEmpty()) importProducts(state);
            state.markLegacyImported();
            return null;
        });
    }
    private void importUsers(StoreState state) throws IOException {
        List<String> lines = lines(users);
        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i).trim().isEmpty()) continue;
            String[] row = lines.get(i).split(",", -1);
            if (row.length != 3 || row[0].trim().isEmpty() || row[1].trim().isEmpty()
                    || !("0".equals(row[2].trim()) || "1".equals(row[2].trim()))) {
                throw new IOException("user.db 第 " + (i + 1) + " 行格式无效"); // 不输出包含密码的原行
            }
            String name = row[0].trim();
            if (state.getUsers().values().stream().anyMatch(u -> u.getUsername().equals(name))) continue;
            String salt = PasswordUtil.newSalt();
            long id = state.nextUserId();
            state.getUsers().put(id, new UserRecord(id, name, PasswordUtil.hash(row[1].trim(), salt), salt,
                    "1".equals(row[2].trim()) ? Role.ADMIN : Role.USER));
        }
    }
    private void importProducts(StoreState state) throws IOException {
        List<String> lines = lines(products);
        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i).trim().isEmpty()) continue;
            String[] row = lines.get(i).split(",", -1);
            if (row.length != 7) throw new IOException("product.db 第 " + (i + 1) + " 行不是 7 列");
            try {
                for (int j = 0; j < row.length; j++) row[j] = row[j].trim();
                Matcher stock = Pattern.compile("^(\\d+)").matcher(row[5]);
                if (row[0].isEmpty() || !stock.find()) throw new IllegalArgumentException();
                long price = new BigDecimal(row[4]).movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValueExact();
                if (price < 0) throw new IllegalArgumentException();
                long id = state.nextProductId();
                state.getProducts().put(id, new ProductDTO(id, row[0], row[1], row[2], row[3], price,
                        Integer.parseInt(stock.group(1)), row[6], row[5]));
            } catch (RuntimeException e) {
                throw new IOException("product.db 第 " + (i + 1) + " 行商品字段无效", e);
            }
        }
    }
    private static List<String> lines(Path path) throws IOException {
        return path == null || !Files.exists(path) ? java.util.Collections.emptyList()
                : Files.readAllLines(path, StandardCharsets.UTF_8);
    }
}
