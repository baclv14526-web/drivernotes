package com.driver.notes

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector

/** Loại ghi chú. `key` là giá trị lưu trong database/file xuất, không đổi dù sau này đổi tên hiển thị. */
enum class PlaceType(val key: String, val label: String, val icon: ImageVector) {
    ROAD("road", "Đường", Icons.Default.Directions),
    OFFICE("office", "Tòa nhà văn phòng", Icons.Default.Business),
    SCHOOL("school", "Trường học", Icons.Default.School),
    AGENCY("agency", "Cơ quan", Icons.Default.AccountBalance),
    HOSPITAL("hospital", "Bệnh viện", Icons.Default.LocalHospital),
    APARTMENT("apartment", "Chung cư", Icons.Default.Apartment),
    MARKET("market", "Chợ / Siêu thị", Icons.Default.Storefront),
    OTHER("other", "Khác", Icons.Default.Place);

    companion object {
        fun fromKey(k: String) = values().firstOrNull { it.key == k } ?: OTHER
    }
}

/** Mức độ lưu ý của loại khách. Thứ tự (ordinal) được lưu trong database, đừng đổi thứ tự. */
enum class AlertLevel(val label: String, val color: Color, val icon: ImageVector) {
    POSITIVE("Tích cực", Color(0xFF2E7D32), Icons.Default.ThumbUp),
    NORMAL("Bình thường", Color(0xFF546E7A), Icons.Default.Person),
    CAUTION("Cần chú ý", Color(0xFFEF6C00), Icons.Default.Warning),
    DANGER("Nguy hiểm", Color(0xFFC62828), Icons.Default.Report);

    companion object {
        fun fromInt(i: Int) = values().getOrElse(i) { NORMAL }
    }
}

/** Các loại khách gợi ý sẵn ở lần mở app đầu tiên; người dùng sửa/xóa/thêm thoải mái. */
val DEFAULT_CUSTOMER_TYPES = listOf(
    CustomerType(name = "Khách thân thiện, tip tốt", level = AlertLevel.POSITIVE.ordinal,
        signs = "Chào hỏi lịch sự, đúng điểm đón, đúng giờ, hay cảm ơn.",
        advice = "Giữ thái độ niềm nở, hỏi nhẹ nhàng khách muốn đi đường nào để chuyến đi thuận lợi."),
    CustomerType(name = "Khách ít nói", level = AlertLevel.NORMAL.ordinal,
        signs = "Lên xe im lặng, hay đeo tai nghe, ít giao tiếp.",
        advice = "Chào ngắn gọn, không bắt chuyện, giữ xe êm và đi đúng lộ trình."),
    CustomerType(name = "Khách chảnh chọe, khó tính", level = AlertLevel.CAUTION.ordinal,
        signs = "Chê xe, yêu cầu chỉnh điều hòa hoặc nhạc liên tục, hay so sánh, giọng kẻ cả.",
        advice = "Giữ bình tĩnh, nhã nhặn, trả lời ngắn gọn. Đáp ứng yêu cầu hợp lý, từ chối nhẹ nhàng yêu cầu vô lý và không tranh cãi."),
    CustomerType(name = "Khách hay đổi điểm đến, mặc cả", level = AlertLevel.CAUTION.ordinal,
        signs = "Đổi điểm đến giữa chuyến, đòi giảm giá hoặc đi ngoài ứng dụng.",
        advice = "Nói rõ mọi thay đổi lộ trình phải cập nhật trên ứng dụng. Không nhận chuyến ngoài ứng dụng."),
    CustomerType(name = "Khách hay hủy, “bom” chuyến", level = AlertLevel.CAUTION.ordinal,
        signs = "Nhắn tin lòng vòng, điểm đón mơ hồ, không bắt máy, hủy khi tài xế đã đến nơi.",
        advice = "Xác nhận điểm đón trước khi chạy, ghi nhớ thời gian chờ và hủy đúng quy định của ứng dụng để được tính phí chờ."),
    CustomerType(name = "Khách say xỉn", level = AlertLevel.CAUTION.ordinal,
        signs = "Nồng nặc mùi rượu bia, nói lớn, đi loạng choạng, có thể nôn.",
        advice = "Chuẩn bị túi hoặc khăn lót, mở cửa sổ, chạy êm, không tranh luận. Có thể từ chối chuyến nếu thấy mất an toàn."),
    CustomerType(name = "Khách côn đồ, đe dọa", level = AlertLevel.DANGER.ordinal,
        signs = "Lời lẽ đe dọa, chửi bới, hung hăng, cố tình gây sự.",
        advice = "Không đáp trả, giữ khoảng cách. Dừng xe ở nơi đông người, sáng đèn. Bật ghi hình hành trình, liên hệ hỗ trợ của ứng dụng. Gọi 113 nếu bị đe dọa trực tiếp.")
)

/** Kết quả của một lần gặp khách. Thứ tự (ordinal) được lưu trong database, đừng đổi thứ tự. */
enum class Outcome(val label: String) {
    SMOOTH("Êm đẹp"), TIP("Có tip"), CANCELLED("Bị hủy"), DISPUTE("Có tranh cãi");

    companion object {
        fun fromInt(i: Int) = values().getOrElse(i) { SMOOTH }
    }
}
