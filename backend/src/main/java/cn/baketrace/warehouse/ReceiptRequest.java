package cn.baketrace.warehouse;

import java.math.BigDecimal;

public record ReceiptRequest(Long itemId, String lotNo, BigDecimal quantity, String sourceRef, String requestId) {
    private static final BigDecimal MAX_QUANTITY = new BigDecimal("999999999999999.999");

    ReceiptRequest validated() {
        if (itemId == null || itemId < 1) {
            throw ApiProblem.invalid("INVALID_ITEM", "请选择已登记的原料品种");
        }
        requirePositiveQuantity(quantity, "入库量");
        return new ReceiptRequest(itemId, requiredText(lotNo, 64, "原料批号"), quantity,
                requiredText(sourceRef, 128, "进货凭证号"), requiredText(requestId, 64, "请求号"));
    }

    static void requirePositiveQuantity(BigDecimal quantity, String label) {
        if (quantity == null || quantity.signum() <= 0 || quantity.compareTo(MAX_QUANTITY) > 0
                || quantity.stripTrailingZeros().scale() > 3) {
            throw ApiProblem.invalid("INVALID_QUANTITY", label + "须大于零，最多 15 位整数和 3 位小数");
        }
    }

    static String requiredText(String value, int limit, String field) {
        String clean = value == null ? "" : value.strip();
        if (clean.isEmpty() || clean.length() > limit) {
            throw ApiProblem.invalid("INVALID_FIELD", field + "不能为空且不能超过 " + limit + " 个字符");
        }
        return clean;
    }
}
