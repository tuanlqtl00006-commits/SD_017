package com.footstyle.demo.config;

import java.util.List;

/**
 * Bảng của phần nhiều chi nhánh. Chỉ THÊM bảng, không sửa bảng cũ: đơn, nhân viên, ca không có dòng ở bảng nối thì thuộc chi nhánh chính,
 * nên dữ liệu có từ trước vẫn đúng. Giống các bảng cùng tên trong database/SD_17.sql (SchemaChiNhanhTest kiểm tra không lệch).
 * Mỗi lệnh chạy riêng, chạy lại nhiều lần vẫn an toàn.
 */
public final class SchemaChiNhanh {

    private SchemaChiNhanh() {
    }

    static final List<String> LENH = List.of(
            "IF OBJECT_ID('chi_nhanh', 'U') IS NULL CREATE TABLE chi_nhanh ( id INT IDENTITY(1,1) PRIMARY KEY, "
                    + "ma_chi_nhanh VARCHAR(20) UNIQUE NOT NULL, ten_chi_nhanh NVARCHAR(100) NOT NULL, dia_chi NVARCHAR(255), "
                    + "sdt VARCHAR(15), la_chinh BIT NOT NULL DEFAULT 0, trang_thai TINYINT NOT NULL DEFAULT 1, "
                    + "ngay_tao DATETIME DEFAULT CURRENT_TIMESTAMP, ngay_cap_nhat DATETIME DEFAULT CURRENT_TIMESTAMP )",
            "IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = 'ux_chi_nhanh_chinh' AND object_id = OBJECT_ID('chi_nhanh')) "
                    + "CREATE UNIQUE INDEX ux_chi_nhanh_chinh ON chi_nhanh (la_chinh) WHERE la_chinh = 1",
            "IF NOT EXISTS (SELECT 1 FROM chi_nhanh WHERE la_chinh = 1) INSERT INTO chi_nhanh (ma_chi_nhanh, ten_chi_nhanh, la_chinh) "
                    + "VALUES ('CN01', N'Cửa hàng chính', 1)",
            "IF OBJECT_ID('ton_kho_chi_nhanh', 'U') IS NULL CREATE TABLE ton_kho_chi_nhanh ( id_chi_nhanh INT NOT NULL, "
                    + "id_san_pham_chi_tiet INT NOT NULL, so_luong INT NOT NULL DEFAULT 0 CHECK (so_luong >= 0), "
                    + "PRIMARY KEY (id_san_pham_chi_tiet, id_chi_nhanh), FOREIGN KEY (id_chi_nhanh) REFERENCES chi_nhanh(id), "
                    + "FOREIGN KEY (id_san_pham_chi_tiet) REFERENCES san_pham_chi_tiet(id) ON DELETE CASCADE )",
            "IF OBJECT_ID('nhan_vien_chi_nhanh', 'U') IS NULL CREATE TABLE nhan_vien_chi_nhanh ( id_nhan_vien INT PRIMARY KEY, "
                    + "id_chi_nhanh INT NOT NULL, FOREIGN KEY (id_nhan_vien) REFERENCES nhan_vien(id) ON DELETE CASCADE, "
                    + "FOREIGN KEY (id_chi_nhanh) REFERENCES chi_nhanh(id) )",
            "IF OBJECT_ID('giao_ca_chi_nhanh', 'U') IS NULL CREATE TABLE giao_ca_chi_nhanh ( id_giao_ca INT PRIMARY KEY, "
                    + "id_chi_nhanh INT NOT NULL, FOREIGN KEY (id_giao_ca) REFERENCES giao_ca(id) ON DELETE CASCADE, "
                    + "FOREIGN KEY (id_chi_nhanh) REFERENCES chi_nhanh(id) )",
            "IF OBJECT_ID('hoa_don_chi_nhanh', 'U') IS NULL CREATE TABLE hoa_don_chi_nhanh ( id_hoa_don INT PRIMARY KEY, "
                    + "id_chi_nhanh INT NOT NULL, FOREIGN KEY (id_hoa_don) REFERENCES hoa_don(id) ON DELETE CASCADE, "
                    + "FOREIGN KEY (id_chi_nhanh) REFERENCES chi_nhanh(id) )",
            "IF OBJECT_ID('phieu_chuyen_hang', 'U') IS NULL CREATE TABLE phieu_chuyen_hang ( id INT IDENTITY(1,1) PRIMARY KEY, "
                    + "ma_phieu VARCHAR(20) UNIQUE NOT NULL, id_chi_nhanh_gui INT NOT NULL, id_chi_nhanh_nhan INT NOT NULL, "
                    + "trang_thai TINYINT NOT NULL DEFAULT 1, ghi_chu NVARCHAR(255), id_nguoi_tao INT NOT NULL, "
                    + "ngay_tao DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP, id_nguoi_ket_thuc INT NULL, ngay_ket_thuc DATETIME NULL, "
                    + "ghi_chu_ket_thuc NVARCHAR(255), CHECK (id_chi_nhanh_gui <> id_chi_nhanh_nhan), "
                    + "FOREIGN KEY (id_chi_nhanh_gui) REFERENCES chi_nhanh(id), FOREIGN KEY (id_chi_nhanh_nhan) REFERENCES chi_nhanh(id), "
                    + "FOREIGN KEY (id_nguoi_tao) REFERENCES nhan_vien(id), FOREIGN KEY (id_nguoi_ket_thuc) REFERENCES nhan_vien(id) )",
            "IF OBJECT_ID('phieu_chuyen_hang_chi_tiet', 'U') IS NULL CREATE TABLE phieu_chuyen_hang_chi_tiet ( id_phieu INT NOT NULL, "
                    + "id_san_pham_chi_tiet INT NOT NULL, so_luong INT NOT NULL CHECK (so_luong > 0), so_luong_nhan INT NULL, "
                    + "PRIMARY KEY (id_phieu, id_san_pham_chi_tiet), FOREIGN KEY (id_phieu) REFERENCES phieu_chuyen_hang(id) ON DELETE CASCADE, "
                    + "FOREIGN KEY (id_san_pham_chi_tiet) REFERENCES san_pham_chi_tiet(id) )");
}
