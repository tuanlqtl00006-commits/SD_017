-- =================================================================
-- LÀM MỚI DỮ LIỆU CHUẨN SẠCH ĐẾN NGÀY HIỆN TẠI (CHẠY SAU SD_17_du_lieu_day_du.sql)
-- Chạy: sqlcmd -S localhost,1433 -d shop_cau_long_footstyle -U sa -P 223600 -C -I -f 65001 -i database\SD_17_lam_moi_du_lieu_sach.sql
-- =================================================================
SET NOCOUNT ON;
SET XACT_ABORT ON;
SET QUOTED_IDENTIFIER ON;
GO

USE shop_cau_long_footstyle;
GO

BEGIN TRAN;

DECLARE @now DATETIME = GETDATE();
DECLARE @today DATE = CAST(@now AS DATE);
DECLARE @yesterday DATE = DATEADD(DAY, -1, @today);
DECLARE @month_start DATETIME = DATEFROMPARTS(YEAR(@today), MONTH(@today), 1);
DECLARE @month_end DATETIME = DATEADD(SECOND, -1, DATEADD(MONTH, 1, @month_start));
DECLARE @next_month_start DATETIME = DATEADD(MONTH, 1, @month_start);
DECLARE @next_month_end DATETIME = DATEADD(SECOND, -1, DATEADD(MONTH, 2, @month_start));
DECLARE @schedule_end DATE = CASE WHEN DATEADD(DAY, 15, @today) > '2026-12-31' THEN DATEADD(DAY, 15, @today) ELSE '2026-12-31' END;

-- =================================================================
-- 1. CHUẨN HÓA DỮ LIỆU GỐC (KHÁCH HÀNG, TỒN KHO, ĐỢT GIẢM GIÁ, CHAT)
-- =================================================================

UPDATE khach_hang
SET ho_ten = N'Lê Quốc Tuấn', ngay_cap_nhat = @now
WHERE ma_khach_hang = 'KH41';

-- Đảm bảo mọi biến thể đều có tồn kho đủ dùng (>= 8)
UPDATE san_pham_chi_tiet
SET so_luong_ton = CASE WHEN so_luong_ton < 8 THEN 12 ELSE so_luong_ton END,
    ngay_cap_nhat = @now
WHERE so_luong_ton < 8;

-- Đồng bộ tên và mô tả đợt giảm giá DGG13
UPDATE dot_giam_gia
SET ten_dot = N'Ưu đãi vợt cho người mới tháng 11',
    mo_ta = N'Vợt Yonex cho người mới giảm 26%'
WHERE ma_dot = 'DGG13';

-- Giữ 2 đợt giảm giá đang chạy hợp lệ quanh ngày hiện tại (DGG15 & DGG16)
UPDATE dot_giam_gia
SET ngay_bat_dau = CASE WHEN ngay_bat_dau > @now THEN DATEADD(DAY, -5, @today) ELSE ngay_bat_dau END,
    ngay_ket_thuc = CASE WHEN ngay_ket_thuc < @now THEN DATEADD(SECOND, -1, DATEADD(DAY, 10, CAST(@today AS DATETIME))) ELSE ngay_ket_thuc END,
    trang_thai = 1
WHERE ma_dot IN ('DGG15', 'DGG16');

-- Dọn sạch chat rác/mồ côi (chỉ giữ nhóm chat chung "Cả cửa hàng" id = 1)
DELETE FROM tin_nhan WHERE id_hoi_thoai <> 1;
DELETE FROM thanh_vien_hoi_thoai WHERE id_hoi_thoai <> 1;
DELETE FROM hoi_thoai WHERE id <> 1;

INSERT INTO thanh_vien_hoi_thoai (id_hoi_thoai, id_nhan_vien, id_tin_nhan_da_doc, ngay_tham_gia)
SELECT 1, nv.id, 0, '2026-11-02T08:00:00'
FROM nhan_vien nv
WHERE nv.trang_thai = 1
  AND NOT EXISTS (
      SELECT 1 FROM thanh_vien_hoi_thoai tv WHERE tv.id_hoi_thoai = 1 AND tv.id_nhan_vien = nv.id
  );

DECLARE @t_chat_1 DATETIME = DATEADD(HOUR, 8, CAST(@yesterday AS DATETIME));
DECLARE @t_chat_2 DATETIME = CASE
    WHEN DATEADD(MINUTE, -30, @now) >= CAST(@today AS DATETIME) THEN DATEADD(MINUTE, -30, @now)
    ELSE DATEADD(MINUTE, 5, CAST(@today AS DATETIME))
END;

INSERT INTO tin_nhan (id_hoi_thoai, loai_nguoi_gui, id_nhan_vien, ten_nguoi_gui, noi_dung, thoi_gian) VALUES
(1, 2, 1, N'Nguyễn Hoàng Long', N'Mọi người nhớ kiểm tra đơn đặt hàng trực tuyến đầu mỗi ca và áp dụng đúng chương trình giảm giá hiện hành nhé.', @t_chat_1),
(1, 2, 4, N'Phạm Minh Anh', N'Dạ vâng anh, em đã kiểm tra tồn kho và chuẩn bị sẵn các đơn giao hôm nay ạ.', @t_chat_2);

UPDATE hoi_thoai SET ngay_cap_nhat = @t_chat_2 WHERE id = 1;

-- =================================================================
-- 2. BỔ SUNG PHIẾU GIẢM GIÁ CÔNG KHAI ĐANG CHẠY & SẮP DIỄN RA
-- =================================================================
IF NOT EXISTS (SELECT 1 FROM phieu_giam_gia WHERE ma_phieu = 'VCHNOEL10')
BEGIN
    INSERT INTO phieu_giam_gia (
        ma_phieu, ten_phieu, doi_tuong_ap_dung, loai_giam, gia_tri_giam,
        giam_toi_da, gia_tri_don_hang_toi_thieu, so_luong, so_luong_da_dung,
        gioi_han_moi_khach, ngay_bat_dau, ngay_ket_thuc, ngay_tao, trang_thai
    ) VALUES (
        'VCHNOEL10', N'Ưu đãi tháng này - Giảm 10%', 1, 1, 10,
        250000, 1000000, 150, 0,
        2, @month_start, @month_end, DATEADD(DAY, -3, @month_start), 1
    );
END;

IF NOT EXISTS (SELECT 1 FROM phieu_giam_gia WHERE ma_phieu = 'VCHDEC50K')
BEGIN
    INSERT INTO phieu_giam_gia (
        ma_phieu, ten_phieu, doi_tuong_ap_dung, loai_giam, gia_tri_giam,
        giam_toi_da, gia_tri_don_hang_toi_thieu, so_luong, so_luong_da_dung,
        gioi_han_moi_khach, ngay_bat_dau, ngay_ket_thuc, ngay_tao, trang_thai
    ) VALUES (
        'VCHDEC50K', N'Giảm 50K cho đơn từ 600K', 1, 2, 50000,
        NULL, 600000, 200, 0,
        3, @month_start, @month_end, DATEADD(DAY, -3, @month_start), 1
    );
END;

IF NOT EXISTS (SELECT 1 FROM phieu_giam_gia WHERE ma_phieu = 'VCHNEW2027')
BEGIN
    INSERT INTO phieu_giam_gia (
        ma_phieu, ten_phieu, doi_tuong_ap_dung, loai_giam, gia_tri_giam,
        giam_toi_da, gia_tri_don_hang_toi_thieu, so_luong, so_luong_da_dung,
        gioi_han_moi_khach, ngay_bat_dau, ngay_ket_thuc, ngay_tao, trang_thai
    ) VALUES (
        'VCHNEW2027', N'Ưu đãi tháng tới - Giảm 15%', 1, 1, 15,
        300000, 1500000, 100, 0,
        1, @next_month_start, @next_month_end, @now, 1
    );
END;

-- =================================================================
-- 3. LẤP KÍN LỊCH LÀM VIỆC TỪ 02/11/2026 ĐẾN @schedule_end (3 CA/NGÀY)
-- =================================================================
DECLARE @nv_ca TABLE (thu_tu INT, id INT);
INSERT INTO @nv_ca (thu_tu, id)
SELECT ROW_NUMBER() OVER (ORDER BY ma_nhan_vien) - 1, id
FROM nhan_vien
WHERE ma_nhan_vien IN ('NV03', 'NV04', 'NV05') AND trang_thai = 1;

DECLARE @ca_list TABLE (thu_tu INT, id INT);
INSERT INTO @ca_list (thu_tu, id)
SELECT ROW_NUMBER() OVER (ORDER BY gio_bat_dau) - 1, id
FROM ca_lam_viec
WHERE trang_thai = 1;

DECLARE @d DATE = '2026-11-02', @day_idx INT = 0;
WHILE @d <= @schedule_end
BEGIN
    INSERT INTO lich_lam_viec (id_nhan_vien, id_ca_lam_viec, ngay_lam, trang_thai)
    SELECT nv.id, ca.id, @d, 1
    FROM @ca_list ca
    JOIN @nv_ca nv ON nv.thu_tu = (@day_idx + ca.thu_tu) % 3
    WHERE NOT EXISTS (
        SELECT 1 FROM lich_lam_viec l WHERE l.ngay_lam = @d AND l.id_ca_lam_viec = ca.id
    )
    AND NOT EXISTS (
        SELECT 1 FROM lich_lam_viec l WHERE l.ngay_lam = @d AND l.id_nhan_vien = nv.id AND l.id_ca_lam_viec = ca.id
    );

    SET @d = DATEADD(DAY, 1, @d);
    SET @day_idx += 1;
END;

-- =================================================================
-- 4. BỔ SUNG GIAO CA & HÓA ĐƠN SẠCH TỪ 02/11/2026 ĐẾN @yesterday
-- =================================================================
DECLARE @spct_pool TABLE (rn INT IDENTITY(1,1), id INT, gia_ban DECIMAL(18,0));
INSERT INTO @spct_pool (id, gia_ban)
SELECT id, gia_ban
FROM san_pham_chi_tiet
WHERE trang_thai = 1 AND so_luong_ton > 0
ORDER BY id;
DECLARE @spct_count INT = (SELECT COUNT(*) FROM @spct_pool);

DECLARE @kh_pool TABLE (
    rn INT IDENTITY(1,1),
    id_kh INT,
    ho_ten NVARCHAR(255),
    sdt VARCHAR(15),
    dia_chi NVARCHAR(500)
);
INSERT INTO @kh_pool (id_kh, ho_ten, sdt, dia_chi)
SELECT kh.id, dc.ho_ten_nguoi_nhan, dc.sdt_nguoi_nhan,
       CONCAT(dc.dia_chi_chi_tiet,
              CASE WHEN NULLIF(dc.phuong_xa, '') IS NOT NULL THEN N', ' + dc.phuong_xa ELSE N'' END,
              CASE WHEN NULLIF(dc.quan_huyen, '') IS NOT NULL THEN N', ' + dc.quan_huyen ELSE N'' END,
              CASE WHEN NULLIF(dc.tinh_thanh, '') IS NOT NULL THEN N', ' + dc.tinh_thanh ELSE N'' END)
FROM khach_hang kh
CROSS APPLY (
    SELECT TOP 1 ho_ten_nguoi_nhan, sdt_nguoi_nhan, dia_chi_chi_tiet, phuong_xa, quan_huyen, tinh_thanh
    FROM dia_chi_khach_hang
    WHERE id_khach_hang = kh.id AND trang_thai = 1
    ORDER BY la_mac_dinh DESC, id ASC
) dc
WHERE kh.trang_thai = 1
ORDER BY kh.id;
DECLARE @kh_count INT = (SELECT COUNT(*) FROM @kh_pool);

DECLARE @id_vch_noel INT = (SELECT id FROM phieu_giam_gia WHERE ma_phieu = 'VCHNOEL10');
DECLARE @id_vch_dec50 INT = (SELECT id FROM phieu_giam_gia WHERE ma_phieu = 'VCHDEC50K');

DECLARE @next_hd_num INT = (SELECT ISNULL(MAX(CAST(SUBSTRING(ma_hoa_don, 3, 20) AS INT)), 956) + 1 FROM hoa_don WHERE ma_hoa_don LIKE 'HD[0-9]%');
DECLARE @next_gc_num INT = (SELECT ISNULL(MAX(CAST(SUBSTRING(ma_giao_ca, 3, 20) AS INT)), 143) + 1 FROM giao_ca WHERE ma_giao_ca LIKE 'GC[0-9]%');

DECLARE @cur_date DATE = '2026-11-02';
DECLARE @step INT = 0;

WHILE @cur_date <= @yesterday
BEGIN
    DECLARE @ca_thu INT = CASE WHEN @cur_date = @yesterday THEN 3 ELSE ((@step % 2) + 1) END;

    DECLARE @id_lich INT, @id_nv INT, @ten_nv NVARCHAR(255), @gio_bd TIME, @gio_kt TIME;
    SELECT TOP 1
        @id_lich = l.id,
        @id_nv = l.id_nhan_vien,
        @ten_nv = nv.ho_ten,
        @gio_bd = c.gio_bat_dau,
        @gio_kt = c.gio_ket_thuc
    FROM lich_lam_viec l
    JOIN ca_lam_viec c ON l.id_ca_lam_viec = c.id
    JOIN nhan_vien nv ON l.id_nhan_vien = nv.id
    WHERE l.ngay_lam = @cur_date AND c.ma_ca = CONCAT('CA0', @ca_thu)
    ORDER BY l.id;

    DECLARE @t_nhan DATETIME = DATEADD(MINUTE, -2, CAST(@cur_date AS DATETIME) + CAST(@gio_bd AS DATETIME));
    DECLARE @t_ket  DATETIME = DATEADD(MINUTE, 5, CAST(@cur_date AS DATETIME) + CAST(@gio_kt AS DATETIME));
    DECLARE @ma_gc VARCHAR(20) = CONCAT('GC', @next_gc_num);
    SET @next_gc_num += 1;

    DECLARE @id_gc INT;
    INSERT INTO giao_ca (
        ma_giao_ca, id_nhan_vien, id_lich_lam_viec, thoi_gian_nhan_ca, tien_dau_ca,
        thoi_gian_ket_ca, so_hoa_don, doanh_thu, tien_mat_thu, chuyen_khoan_thu,
        tien_mat_he_thong, tien_mat_thuc_te, chenh_lech, tien_ban_giao, trang_thai
    ) VALUES (
        @ma_gc, @id_nv, @id_lich, @t_nhan, 1000000,
        @t_ket, 0, 0, 0, 0,
        1000000, 1000000, 0, 1000000, 2
    );
    SET @id_gc = SCOPE_IDENTITY();

    DECLARE @pos_orders INT = CASE WHEN (@step % 3 = 0 OR @cur_date >= DATEADD(DAY, -7, @today)) THEN 2 ELSE 1 END;
    DECLARE @p INT = 1;
    DECLARE @gc_so_hd INT = 0, @gc_tm DECIMAL(18,0) = 0, @gc_ck DECIMAL(18,0) = 0;

    WHILE @p <= @pos_orders
    BEGIN
        DECLARE @spct_rn INT = ((@step * 7 + @p * 13) % @spct_count) + 1;
        DECLARE @id_spct INT, @gia DECIMAL(18,0);
        SELECT @id_spct = id, @gia = gia_ban FROM @spct_pool WHERE rn = @spct_rn;

        DECLARE @sl INT = CASE WHEN @gia < 1500000 AND (@step + @p) % 2 = 0 THEN 2 ELSE 1 END;
        DECLARE @tong DECIMAL(18,0) = @gia * @sl;

        DECLARE @id_pgg INT = NULL, @giam DECIMAL(18,0) = 0;
        IF @cur_date >= CAST(@month_start AS DATE) AND (@step + @p) % 4 = 0 AND @tong >= 1000000
        BEGIN
            SET @id_pgg = @id_vch_noel;
            SET @giam = CASE WHEN FLOOR(@tong * 0.10) > 250000 THEN 250000 ELSE FLOOR(@tong * 0.10) END;
        END
        ELSE IF @cur_date >= CAST(@month_start AS DATE) AND (@step + @p) % 5 = 0 AND @tong >= 600000
        BEGIN
            SET @id_pgg = @id_vch_dec50;
            SET @giam = 50000;
        END

        DECLARE @thanh_tien DECIMAL(18,0) = @tong - @giam;
        DECLARE @pttt INT = CASE WHEN (@step + @p) % 2 = 0 THEN 2 ELSE 1 END;
        DECLARE @kh_id_pos INT = CASE WHEN (@step + @p) % 3 = 0 THEN NULL ELSE (SELECT id_kh FROM @kh_pool WHERE rn = ((@step * 3 + @p * 5) % @kh_count) + 1) END;
        DECLARE @t_hd DATETIME = DATEADD(MINUTE, 45 * @p + (@step % 25), @t_nhan);
        DECLARE @ma_hd VARCHAR(50) = CONCAT('HD', @next_hd_num);
        SET @next_hd_num += 1;

        DECLARE @id_hd INT;
        INSERT INTO hoa_don (
            id_nhan_vien, id_khach_hang, id_phieu_giam_gia, id_phuong_thuc_thanh_toan,
            ma_hoa_don, loai_hoa_don, tong_tien, so_tien_giam, phi_van_chuyen, thanh_tien,
            ngay_tao, ngay_cap_nhat, trang_thai, id_giao_ca
        ) VALUES (
            @id_nv, @kh_id_pos, @id_pgg, @pttt,
            @ma_hd, 1, @tong, @giam, 0, @thanh_tien,
            @t_hd, DATEADD(MINUTE, 8, @t_hd), 6, @id_gc
        );
        SET @id_hd = SCOPE_IDENTITY();

        INSERT INTO hoa_don_chi_tiet (id_hoa_don, id_san_pham_chi_tiet, so_luong, don_gia, thanh_tien, trang_thai)
        VALUES (@id_hd, @id_spct, @sl, @gia, @tong, 1);

        INSERT INTO lich_su_hoa_don (id_hoa_don, nguoi_thao_tac, hanh_dong, thoi_gian, mo_ta) VALUES
        (@id_hd, @ten_nv, N'Tạo đơn hàng', @t_hd, N'Tạo hóa đơn tại quầy'),
        (@id_hd, @ten_nv, N'Đã hoàn thành', DATEADD(MINUTE, 8, @t_hd), N'Khách đã thanh toán, nhận hàng tại cửa hàng');

        INSERT INTO lich_su_thanh_toan (id_hoa_don, so_tien, ma_giao_dich, thoi_gian, trang_thai, mo_ta, nguoi_nhan, id_phuong_thuc_thanh_toan)
        VALUES (
            @id_hd, @thanh_tien,
            CASE WHEN @pttt = 2 THEN CONCAT('FT26', RIGHT('00000000' + CAST(@id_hd * 7919 AS VARCHAR(20)), 8)) ELSE NULL END,
            DATEADD(MINUTE, 8, @t_hd), 1,
            CASE WHEN @pttt = 2 THEN N'Chuyển khoản tại quầy' ELSE N'Thanh toán tiền mặt tại quầy' END,
            @ten_nv, @pttt
        );

        SET @gc_so_hd += 1;
        IF @pttt = 1 SET @gc_tm += @thanh_tien ELSE SET @gc_ck += @thanh_tien;
        SET @p += 1;
    END;

    UPDATE giao_ca
    SET so_hoa_don = @gc_so_hd,
        tien_mat_thu = @gc_tm,
        chuyen_khoan_thu = @gc_ck,
        doanh_thu = @gc_tm + @gc_ck,
        tien_mat_he_thong = 1000000 + @gc_tm,
        tien_mat_thuc_te = 1000000 + @gc_tm,
        chenh_lech = 0,
        tien_ban_giao = 1000000
    WHERE id = @id_gc;

    -- 1 đơn TRỰC TUYẾN mỗi ngày
    DECLARE @kh_rn INT = ((@step * 5 + 11) % @kh_count) + 1;
    DECLARE @o_kh INT, @o_ten NVARCHAR(255), @o_sdt VARCHAR(15), @o_dc NVARCHAR(500);
    SELECT @o_kh = id_kh, @o_ten = ho_ten, @o_sdt = sdt, @o_dc = dia_chi FROM @kh_pool WHERE rn = @kh_rn;

    DECLARE @o_spct_rn INT = ((@step * 11 + 3) % @spct_count) + 1;
    DECLARE @o_spct INT, @o_gia DECIMAL(18,0);
    SELECT @o_spct = id, @o_gia = gia_ban FROM @spct_pool WHERE rn = @o_spct_rn;

    DECLARE @o_sl INT = CASE WHEN @o_gia < 1200000 THEN 2 ELSE 1 END;
    DECLARE @o_tong DECIMAL(18,0) = @o_gia * @o_sl;
    DECLARE @o_pgg INT = NULL, @o_giam DECIMAL(18,0) = 0;
    IF @cur_date >= CAST(@month_start AS DATE) AND @step % 3 = 1 AND @o_tong >= 1000000
    BEGIN
        SET @o_pgg = @id_vch_noel;
        SET @o_giam = CASE WHEN FLOOR(@o_tong * 0.10) > 250000 THEN 250000 ELSE FLOOR(@o_tong * 0.10) END;
    END
    DECLARE @o_ship DECIMAL(18,0) = CASE WHEN @o_tong >= 2000000 THEN 0 ELSE 25000 END;
    DECLARE @o_tt DECIMAL(18,0) = @o_tong - @o_giam + @o_ship;
    DECLARE @o_pttt INT = CASE WHEN @step % 3 = 0 THEN 2 ELSE 3 END;
    DECLARE @o_dvvc NVARCHAR(255) = CASE @step % 3 WHEN 0 THEN N'Giao Hàng Nhanh' WHEN 1 THEN N'Viettel Post' ELSE N'Giao Hàng Tiết Kiệm' END;

    DECLARE @o_status TINYINT = 6;
    IF @cur_date = @yesterday SET @o_status = 4;
    ELSE IF @cur_date = DATEADD(DAY, -2, @today) SET @o_status = 5;
    ELSE IF @step % 15 = 7 SET @o_status = 0;
    ELSE IF @step % 20 = 13 SET @o_status = 8;

    DECLARE @o_t_tao DATETIME = DATEADD(MINUTE, 15 + (@step * 17) % 45, DATEADD(HOUR, 9 + (@step % 10), CAST(@cur_date AS DATETIME)));
    DECLARE @o_ma VARCHAR(50) = CONCAT('HD', @next_hd_num);
    SET @next_hd_num += 1;

    DECLARE @o_id_hd INT;
    INSERT INTO hoa_don (
        id_nhan_vien, id_khach_hang, id_phieu_giam_gia, id_phuong_thuc_thanh_toan,
        ma_hoa_don, loai_hoa_don, tong_tien, so_tien_giam, phi_van_chuyen, thanh_tien,
        don_vi_van_chuyen, ho_ten_nguoi_nhan, sdt_nguoi_nhan, dia_chi_giao_hang,
        ngay_giao_du_kien, ngay_giao_thuc_te, ngay_tao, ngay_cap_nhat, trang_thai, id_giao_ca
    ) VALUES (
        CASE WHEN @o_status = 1 THEN NULL ELSE @id_nv END,
        @o_kh, @o_pgg, @o_pttt,
        @o_ma, 2, @o_tong, @o_giam, @o_ship, @o_tt,
        @o_dvvc, @o_ten, @o_sdt, @o_dc,
        DATEADD(DAY, 3, @o_t_tao),
        CASE WHEN @o_status IN (5, 6) THEN DATEADD(DAY, 2, @o_t_tao) ELSE NULL END,
        @o_t_tao,
        CASE WHEN @o_status = 6 THEN DATEADD(DAY, 2, @o_t_tao) ELSE DATEADD(HOUR, 4, @o_t_tao) END,
        @o_status, NULL
    );
    SET @o_id_hd = SCOPE_IDENTITY();

    INSERT INTO hoa_don_chi_tiet (id_hoa_don, id_san_pham_chi_tiet, so_luong, don_gia, thanh_tien, trang_thai)
    VALUES (@o_id_hd, @o_spct, @o_sl, @o_gia, @o_tong, 1);

    INSERT INTO lich_su_hoa_don (id_hoa_don, nguoi_thao_tac, hanh_dong, thoi_gian, mo_ta)
    VALUES (@o_id_hd, N'Khách hàng', N'Tạo đơn hàng', @o_t_tao, N'Khách đặt hàng online');

    IF @o_status = 0
    BEGIN
        INSERT INTO lich_su_hoa_don (id_hoa_don, nguoi_thao_tac, hanh_dong, thoi_gian, mo_ta)
        VALUES (@o_id_hd, @ten_nv, N'Đã hủy', DATEADD(HOUR, 2, @o_t_tao), N'Khách hàng yêu cầu hủy đơn trước khi giao');
    END
    ELSE
    BEGIN
        INSERT INTO lich_su_hoa_don (id_hoa_don, nguoi_thao_tac, hanh_dong, thoi_gian, mo_ta) VALUES
        (@o_id_hd, @ten_nv, N'Đã xác nhận', DATEADD(MINUTE, 30, @o_t_tao), N'Nhân viên xác nhận đơn hàng'),
        (@o_id_hd, @ten_nv, N'Chờ giao hàng', DATEADD(HOUR, 2, @o_t_tao), N'Đã đóng gói và bàn giao cho đơn vị vận chuyển'),
        (@o_id_hd, @ten_nv, N'Đang giao hàng', DATEADD(HOUR, 5, @o_t_tao), N'Đơn vị vận chuyển đang giao hàng tới khách');

        IF @o_status = 8
        BEGIN
            INSERT INTO lich_su_hoa_don (id_hoa_don, nguoi_thao_tac, hanh_dong, thoi_gian, mo_ta)
            VALUES (@o_id_hd, @ten_nv, N'Giao hàng thất bại', DATEADD(DAY, 2, @o_t_tao), N'Không liên hệ được với người nhận sau 3 lần giao');
        END
        ELSE IF @o_status IN (5, 6)
        BEGIN
            INSERT INTO lich_su_hoa_don (id_hoa_don, nguoi_thao_tac, hanh_dong, thoi_gian, mo_ta)
            VALUES (@o_id_hd, @ten_nv, N'Đã giao hàng', DATEADD(DAY, 2, @o_t_tao), N'Giao hàng thành công tới khách hàng');

            IF @o_status = 6
            BEGIN
                INSERT INTO lich_su_hoa_don (id_hoa_don, nguoi_thao_tac, hanh_dong, thoi_gian, mo_ta)
                VALUES (@o_id_hd, @ten_nv, N'Đã hoàn thành', DATEADD(HOUR, 1, DATEADD(DAY, 2, @o_t_tao)), N'Đơn hàng hoàn thành');
            END
        END
    END

    IF @o_status = 6 OR (@o_pttt = 2 AND @o_status NOT IN (0, 8))
    BEGIN
        INSERT INTO lich_su_thanh_toan (id_hoa_don, so_tien, ma_giao_dich, thoi_gian, trang_thai, mo_ta, nguoi_nhan, id_phuong_thuc_thanh_toan)
        VALUES (
            @o_id_hd, @o_tt,
            CASE WHEN @o_pttt = 2 THEN CONCAT('VNP26', RIGHT('00000000' + CAST(@o_id_hd * 6551 AS VARCHAR(20)), 8)) ELSE NULL END,
            CASE WHEN @o_pttt = 2 THEN DATEADD(MINUTE, 5, @o_t_tao) ELSE DATEADD(DAY, 2, @o_t_tao) END,
            1,
            CASE WHEN @o_pttt = 2 THEN N'Thanh toán chuyển khoản online' ELSE N'Thu hộ COD khi giao hàng' END,
            @ten_nv, @o_pttt
        );
    END

    SET @cur_date = DATEADD(DAY, 1, @cur_date);
    SET @step += 1;
END;

-- =================================================================
-- 5. TẠO 6 HÓA ĐƠN CHUẨN CHO NGÀY HÔM NAY (@today) ĐỂ DEMO NGAY
-- =================================================================
DECLARE @day0 DATETIME = CAST(@today AS DATETIME);
DECLARE @t1 DATETIME = CASE WHEN DATEADD(MINUTE, -90, @now) >= @day0 THEN DATEADD(MINUTE, -90, @now) ELSE DATEADD(MINUTE, 5, @day0) END;
DECLARE @t2 DATETIME = CASE WHEN DATEADD(MINUTE, -65, @now) >= @day0 THEN DATEADD(MINUTE, -65, @now) ELSE DATEADD(MINUTE, 10, @day0) END;
DECLARE @t3 DATETIME = CASE WHEN DATEADD(MINUTE, -50, @now) >= @day0 THEN DATEADD(MINUTE, -50, @now) ELSE DATEADD(MINUTE, 15, @day0) END;
DECLARE @t4 DATETIME = CASE WHEN DATEADD(MINUTE, -20, @now) >= @day0 THEN DATEADD(MINUTE, -20, @now) ELSE DATEADD(MINUTE, 20, @day0) END;
DECLARE @t5 DATETIME = CASE WHEN DATEADD(MINUTE, -40, @now) >= @day0 THEN DATEADD(MINUTE, -40, @now) ELSE DATEADD(MINUTE, 12, @day0) END;
DECLARE @t6 DATETIME = CASE WHEN DATEADD(MINUTE, -110, @now) >= @day0 THEN DATEADD(MINUTE, -110, @now) ELSE DATEADD(MINUTE, 3, @day0) END;

-- 5.1 Đơn tại quầy #1 (Tiền mặt, Hoàn thành, Quản lý NV01)
DECLARE @hd1 INT, @ma1 VARCHAR(50) = CONCAT('HD', @next_hd_num); SET @next_hd_num += 1;
DECLARE @g1 DECIMAL(18,0) = (SELECT gia_ban FROM san_pham_chi_tiet WHERE id = 1);
INSERT INTO hoa_don (id_nhan_vien, id_khach_hang, id_phieu_giam_gia, id_phuong_thuc_thanh_toan, ma_hoa_don, loai_hoa_don, tong_tien, so_tien_giam, phi_van_chuyen, thanh_tien, ngay_tao, ngay_cap_nhat, trang_thai, id_giao_ca)
VALUES (1, 1, @id_vch_noel, 1, @ma1, 1, @g1, 250000, 0, @g1 - 250000, @t1, DATEADD(MINUTE, 5, @t1), 6, NULL);
SET @hd1 = SCOPE_IDENTITY();
INSERT INTO hoa_don_chi_tiet (id_hoa_don, id_san_pham_chi_tiet, so_luong, don_gia, thanh_tien, trang_thai) VALUES (@hd1, 1, 1, @g1, @g1, 1);
INSERT INTO lich_su_hoa_don (id_hoa_don, nguoi_thao_tac, hanh_dong, thoi_gian, mo_ta) VALUES
(@hd1, N'Nguyễn Hoàng Long', N'Tạo đơn hàng', @t1, N'Tạo hóa đơn tại quầy'),
(@hd1, N'Nguyễn Hoàng Long', N'Đã hoàn thành', DATEADD(MINUTE, 5, @t1), N'Khách đã thanh toán, nhận hàng tại cửa hàng');
INSERT INTO lich_su_thanh_toan (id_hoa_don, so_tien, ma_giao_dich, thoi_gian, trang_thai, mo_ta, nguoi_nhan, id_phuong_thuc_thanh_toan)
VALUES (@hd1, @g1 - 250000, NULL, DATEADD(MINUTE, 5, @t1), 1, N'Thanh toán tiền mặt tại quầy', N'Nguyễn Hoàng Long', 1);

-- 5.2 Đơn tại quầy #2 (Chuyển khoản, Hoàn thành, Khách vãng lai)
DECLARE @hd2 INT, @ma2 VARCHAR(50) = CONCAT('HD', @next_hd_num); SET @next_hd_num += 1;
DECLARE @g2 DECIMAL(18,0) = (SELECT gia_ban FROM san_pham_chi_tiet WHERE id = 2);
INSERT INTO hoa_don (id_nhan_vien, id_khach_hang, id_phieu_giam_gia, id_phuong_thuc_thanh_toan, ma_hoa_don, loai_hoa_don, tong_tien, so_tien_giam, phi_van_chuyen, thanh_tien, ngay_tao, ngay_cap_nhat, trang_thai, id_giao_ca)
VALUES (1, NULL, NULL, 2, @ma2, 1, @g2, 0, 0, @g2, @t2, DATEADD(MINUTE, 5, @t2), 6, NULL);
SET @hd2 = SCOPE_IDENTITY();
INSERT INTO hoa_don_chi_tiet (id_hoa_don, id_san_pham_chi_tiet, so_luong, don_gia, thanh_tien, trang_thai) VALUES (@hd2, 2, 1, @g2, @g2, 1);
INSERT INTO lich_su_hoa_don (id_hoa_don, nguoi_thao_tac, hanh_dong, thoi_gian, mo_ta) VALUES
(@hd2, N'Nguyễn Hoàng Long', N'Tạo đơn hàng', @t2, N'Tạo hóa đơn tại quầy'),
(@hd2, N'Nguyễn Hoàng Long', N'Đã hoàn thành', DATEADD(MINUTE, 5, @t2), N'Khách đã thanh toán, nhận hàng tại cửa hàng');
INSERT INTO lich_su_thanh_toan (id_hoa_don, so_tien, ma_giao_dich, thoi_gian, trang_thai, mo_ta, nguoi_nhan, id_phuong_thuc_thanh_toan)
VALUES (@hd2, @g2, CONCAT('FT', CONVERT(VARCHAR(8), @today, 112), '01'), DATEADD(MINUTE, 5, @t2), 1, N'Chuyển khoản tại quầy', N'Nguyễn Hoàng Long', 2);

-- 5.3 Đơn online #1 (Chờ xác nhận, COD)
DECLARE @hd3 INT, @ma3 VARCHAR(50) = CONCAT('HD', @next_hd_num); SET @next_hd_num += 1;
DECLARE @g3 DECIMAL(18,0) = (SELECT gia_ban FROM san_pham_chi_tiet WHERE id = 25);
DECLARE @ship3 DECIMAL(18,0) = CASE WHEN @g3 >= 2000000 THEN 0 ELSE 25000 END;
INSERT INTO hoa_don (id_nhan_vien, id_khach_hang, id_phieu_giam_gia, id_phuong_thuc_thanh_toan, ma_hoa_don, loai_hoa_don, tong_tien, so_tien_giam, phi_van_chuyen, thanh_tien, don_vi_van_chuyen, ho_ten_nguoi_nhan, sdt_nguoi_nhan, dia_chi_giao_hang, ngay_giao_du_kien, ngay_tao, ngay_cap_nhat, trang_thai, id_giao_ca)
VALUES (NULL, 2, @id_vch_dec50, 3, @ma3, 2, @g3, 50000, @ship3, @g3 - 50000 + @ship3, N'Giao Hàng Nhanh', N'Trần Văn Hùng', '0901000002', N'45 Lê Lợi, Phường Bến Thành, Quận 1, Thành phố Hồ Chí Minh', DATEADD(DAY, 3, @t3), @t3, @t3, 1, NULL);
SET @hd3 = SCOPE_IDENTITY();
INSERT INTO hoa_don_chi_tiet (id_hoa_don, id_san_pham_chi_tiet, so_luong, don_gia, thanh_tien, trang_thai) VALUES (@hd3, 25, 1, @g3, @g3, 1);
INSERT INTO lich_su_hoa_don (id_hoa_don, nguoi_thao_tac, hanh_dong, thoi_gian, mo_ta)
VALUES (@hd3, N'Khách hàng', N'Tạo đơn hàng', @t3, N'Khách đặt hàng online');

-- 5.4 Đơn online #2 (Chờ xác nhận, Chuyển khoản)
DECLARE @hd4 INT, @ma4 VARCHAR(50) = CONCAT('HD', @next_hd_num); SET @next_hd_num += 1;
DECLARE @g4 DECIMAL(18,0) = (SELECT gia_ban FROM san_pham_chi_tiet WHERE id = 18);
INSERT INTO hoa_don (id_nhan_vien, id_khach_hang, id_phieu_giam_gia, id_phuong_thuc_thanh_toan, ma_hoa_don, loai_hoa_don, tong_tien, so_tien_giam, phi_van_chuyen, thanh_tien, don_vi_van_chuyen, ho_ten_nguoi_nhan, sdt_nguoi_nhan, dia_chi_giao_hang, ngay_giao_du_kien, ngay_tao, ngay_cap_nhat, trang_thai, id_giao_ca)
VALUES (NULL, 43, @id_vch_noel, 2, @ma4, 2, @g4, 250000, 0, @g4 - 250000, N'Viettel Post', N'Lê Quốc Tuấn', '0379992712', N'123 Đường Cầu Diễn, Phường Phú Diễn, Thành phố Hà Nội', DATEADD(DAY, 3, @t4), @t4, @t4, 1, NULL);
SET @hd4 = SCOPE_IDENTITY();
INSERT INTO hoa_don_chi_tiet (id_hoa_don, id_san_pham_chi_tiet, so_luong, don_gia, thanh_tien, trang_thai) VALUES (@hd4, 18, 1, @g4, @g4, 1);
INSERT INTO lich_su_hoa_don (id_hoa_don, nguoi_thao_tac, hanh_dong, thoi_gian, mo_ta)
VALUES (@hd4, N'Khách hàng', N'Tạo đơn hàng', @t4, N'Khách đặt hàng online');
INSERT INTO lich_su_thanh_toan (id_hoa_don, so_tien, ma_giao_dich, thoi_gian, trang_thai, mo_ta, nguoi_nhan, id_phuong_thuc_thanh_toan)
VALUES (@hd4, @g4 - 250000, CONCAT('VNP', CONVERT(VARCHAR(8), @today, 112), '02'), DATEADD(MINUTE, 1, @t4), 1, N'Thanh toán chuyển khoản online', N'Hệ thống', 2);

-- 5.5 Đơn online #3 (Đã xác nhận, COD)
DECLARE @hd5 INT, @ma5 VARCHAR(50) = CONCAT('HD', @next_hd_num); SET @next_hd_num += 1;
DECLARE @g5 DECIMAL(18,0) = (SELECT gia_ban FROM san_pham_chi_tiet WHERE id = 35);
DECLARE @ship5 DECIMAL(18,0) = CASE WHEN @g5 >= 2000000 THEN 0 ELSE 25000 END;
INSERT INTO hoa_don (id_nhan_vien, id_khach_hang, id_phieu_giam_gia, id_phuong_thuc_thanh_toan, ma_hoa_don, loai_hoa_don, tong_tien, so_tien_giam, phi_van_chuyen, thanh_tien, don_vi_van_chuyen, ho_ten_nguoi_nhan, sdt_nguoi_nhan, dia_chi_giao_hang, ngay_giao_du_kien, ngay_tao, ngay_cap_nhat, trang_thai, id_giao_ca)
VALUES (4, 3, NULL, 3, @ma5, 2, @g5, 0, @ship5, @g5 + @ship5, N'Giao Hàng Tiết Kiệm', N'Lê Minh Tuấn', '0901000003', N'8 Trần Phú, Phường Hải Châu 1, Quận Hải Châu, Thành phố Đà Nẵng', DATEADD(DAY, 3, @t5), @t5, DATEADD(MINUTE, 10, @t5), 2, NULL);
SET @hd5 = SCOPE_IDENTITY();
INSERT INTO hoa_don_chi_tiet (id_hoa_don, id_san_pham_chi_tiet, so_luong, don_gia, thanh_tien, trang_thai) VALUES (@hd5, 35, 1, @g5, @g5, 1);
INSERT INTO lich_su_hoa_don (id_hoa_don, nguoi_thao_tac, hanh_dong, thoi_gian, mo_ta) VALUES
(@hd5, N'Khách hàng', N'Tạo đơn hàng', @t5, N'Khách đặt hàng online'),
(@hd5, N'Phạm Minh Anh', N'Đã xác nhận', DATEADD(MINUTE, 10, @t5), N'Nhân viên xác nhận đơn hàng');

-- 5.6 Đơn online #4 (Đang giao hàng, COD)
DECLARE @hd6 INT, @ma6 VARCHAR(50) = CONCAT('HD', @next_hd_num); SET @next_hd_num += 1;
DECLARE @g6 DECIMAL(18,0) = (SELECT gia_ban FROM san_pham_chi_tiet WHERE id = 42);
DECLARE @ship6 DECIMAL(18,0) = CASE WHEN @g6 >= 2000000 THEN 0 ELSE 25000 END;
INSERT INTO hoa_don (id_nhan_vien, id_khach_hang, id_phieu_giam_gia, id_phuong_thuc_thanh_toan, ma_hoa_don, loai_hoa_don, tong_tien, so_tien_giam, phi_van_chuyen, thanh_tien, don_vi_van_chuyen, ho_ten_nguoi_nhan, sdt_nguoi_nhan, dia_chi_giao_hang, ngay_giao_du_kien, ngay_tao, ngay_cap_nhat, trang_thai, id_giao_ca)
VALUES (4, 4, NULL, 3, @ma6, 2, @g6, 0, @ship6, @g6 + @ship6, N'Giao Hàng Nhanh', N'Phạm Thu Hằng', '0901000004', N'88 Hoàng Quốc Việt, Phường Nghĩa Đô, Quận Cầu Giấy, Thành phố Hà Nội', DATEADD(DAY, 2, @t6), @t6, DATEADD(MINUTE, 45, @t6), 4, NULL);
SET @hd6 = SCOPE_IDENTITY();
INSERT INTO hoa_don_chi_tiet (id_hoa_don, id_san_pham_chi_tiet, so_luong, don_gia, thanh_tien, trang_thai) VALUES (@hd6, 42, 1, @g6, @g6, 1);
INSERT INTO lich_su_hoa_don (id_hoa_don, nguoi_thao_tac, hanh_dong, thoi_gian, mo_ta) VALUES
(@hd6, N'Khách hàng', N'Tạo đơn hàng', @t6, N'Khách đặt hàng online'),
(@hd6, N'Phạm Minh Anh', N'Đã xác nhận', DATEADD(MINUTE, 10, @t6), N'Nhân viên xác nhận đơn hàng'),
(@hd6, N'Phạm Minh Anh', N'Chờ giao hàng', DATEADD(MINUTE, 25, @t6), N'Đã đóng gói và bàn giao cho đơn vị vận chuyển'),
(@hd6, N'Phạm Minh Anh', N'Đang giao hàng', DATEADD(MINUTE, 45, @t6), N'Đơn vị vận chuyển đang giao hàng tới khách');

-- Đồng bộ số lượng đã dùng cho các phiếu mới
UPDATE phieu_giam_gia
SET so_luong_da_dung = (SELECT COUNT(*) FROM hoa_don WHERE id_phieu_giam_gia = phieu_giam_gia.id AND trang_thai <> 0)
WHERE ma_phieu IN ('VCHNOEL10', 'VCHDEC50K', 'VCHNEW2027');

COMMIT TRAN;
PRINT N'Hoàn tất làm mới dữ liệu chuẩn sạch đến ngày ' + CONVERT(VARCHAR(10), @today, 103) + N'!';
GO
