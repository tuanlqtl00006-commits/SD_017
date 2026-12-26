package com.footstyle.demo.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/** Bảng chi nhánh được tạo ở 3 nơi (backend khi khởi động, SD_17.sql, SD_17_du_lieu_day_du.sql): ba nơi phải giống nhau. */
class SchemaChiNhanhTest {

    @Test
    void haiFileSqlCoDuCacLenhCuaBackend() throws Exception {
        for (String ten : new String[] {"SD_17.sql", "SD_17_du_lieu_day_du.sql"}) {
            String sql = Files.readString(SchemaGiaiDoan3Test.timFile(ten), StandardCharsets.UTF_8);
            for (String lenh : SchemaChiNhanh.LENH) assertTrue(sql.contains(lenh + ";"), ten + " thiếu / khác lệnh:\n" + lenh);
        }
    }

    @Test
    void chiThemBangMoi_khongDungToiBangCu() {
        for (String lenh : SchemaChiNhanh.LENH) {
            assertTrue(Pattern.compile("^IF (OBJECT_ID|NOT EXISTS)").matcher(lenh).find(), "Chạy lại phải an toàn: " + lenh);
            assertTrue(!Pattern.compile("\\b(ALTER|DROP|DELETE|UPDATE|TRUNCATE)\\b").matcher(lenh.replace("ON DELETE CASCADE", "")).find(), lenh);
        }
        assertEquals(7, SchemaChiNhanh.LENH.stream().filter(l -> l.contains("CREATE TABLE")).count());
    }
}
