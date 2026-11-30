package com.footstyle.demo.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import org.junit.jupiter.api.Test;

/**
 * Spring Boot đọc application.properties theo ISO-8859-1 (giống java.util.Properties): chữ có dấu gõ thẳng vào GIÁ TRỊ sẽ bị
 * đọc sai (trợ lý ảo từng trả lời địa chỉ "Sá» 15 ngÃµ 120 Tráº§n PhÃº"). Giá trị có dấu phải viết dạng \\uXXXX; chú thích (#) thì gõ thoải mái.
 */
class ApplicationPropertiesTest {

    private static byte[] docFile() throws IOException {
        try (InputStream in = ApplicationPropertiesTest.class.getResourceAsStream("/application.properties")) {
            assertNotNull(in, "không thấy application.properties trên classpath");
            return in.readAllBytes();
        }
    }

    @Test
    void giaTriKhongCoChuCoDauGoThang() throws IOException {
        List<String> sai = new ArrayList<>();
        String[] dong = new String(docFile(), StandardCharsets.UTF_8).split("\r?\n");
        for (int i = 0; i < dong.length; i++) {
            String d = dong[i].strip();
            if (d.isEmpty() || d.startsWith("#") || d.startsWith("!")) continue;
            if (!d.chars().allMatch(c -> c < 128)) sai.add("dòng " + (i + 1) + ": " + d);
        }
        assertTrue(sai.isEmpty(), "Viết chữ có dấu dạng \\uXXXX: " + sai);
    }

    @Test
    void thongTinCuaHang_docRaDungTiengViet() throws IOException {
        Properties p = new Properties();
        try (InputStream in = new java.io.ByteArrayInputStream(docFile())) {
            p.load(in); // ISO-8859-1 + giải mã \\uXXXX, đúng cách Spring Boot đọc
        }
        assertEquals("${APP_CUA_HANG_DIA_CHI:123 Đường Cầu Diễn, Bắc Từ Liêm, Hà Nội}", p.getProperty("app.cua-hang.dia-chi"));
        assertEquals("${APP_CUA_HANG_GIO_MO_CUA:8:00 - 21:30 tất cả các ngày trong tuần}", p.getProperty("app.cua-hang.gio-mo-cua"));
    }
}
