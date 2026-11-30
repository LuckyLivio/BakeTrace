package cn.baketrace.warehouse;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import static cn.baketrace.warehouse.ReceiptRequest.requiredText;
import static cn.baketrace.warehouse.ReceiptRequest.requirePositiveQuantity;

final class PostingRequests {
    private PostingRequests() {}

    record Line(String lotNo, BigDecimal quantity) {}

    record Production(String requestId, Long outputItemId, String outputLotNo, BigDecimal outputQuantity,
                      List<Line> lines) {
        Production validated() {
            if (outputItemId == null || outputItemId < 1) {
                throw ApiProblem.invalid("INVALID_ITEM", "请选择产出品种");
            }
            requirePositiveQuantity(outputQuantity, "实产量");
            return new Production(requiredText(requestId, 64, "请求号"), outputItemId,
                    requiredText(outputLotNo, 64, "产出批号"), outputQuantity, validateLines(lines));
        }
    }

    record Shipment(String requestId, Long storeId, List<Line> lines) {
        Shipment validated() {
            if (storeId == null || storeId < 1) {
                throw ApiProblem.invalid("INVALID_STORE", "请选择收货门店");
            }
            return new Shipment(requiredText(requestId, 64, "请求号"), storeId, validateLines(lines));
        }
    }

    private static List<Line> validateLines(List<Line> lines) {
        if (lines == null || lines.isEmpty()) {
            throw ApiProblem.invalid("INVALID_LINES", "单据至少需要一行明细");
        }
        var clean = new ArrayList<Line>(lines.size());
        for (int i = 0; i < lines.size(); i++) {
            var line = lines.get(i);
            String label = "第 " + (i + 1) + " 行";
            if (line == null) {
                throw ApiProblem.invalid("INVALID_LINES", label + "缺少批次和数量");
            }
            String lotNo = requiredText(line.lotNo(), 64, label + "批号");
            requirePositiveQuantity(line.quantity(), label + "数量");
            clean.add(new Line(lotNo, line.quantity()));
        }
        return clean;
    }
}
