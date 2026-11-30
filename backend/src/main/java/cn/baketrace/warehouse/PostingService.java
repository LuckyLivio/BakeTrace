package cn.baketrace.warehouse;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
public class PostingService {
    private final InventoryMapper inventory;
    private final PostingMapper mapper;

    public PostingService(InventoryMapper inventory, PostingMapper mapper) {
        this.inventory = inventory;
        this.mapper = mapper;
    }

    record Result(boolean created, String documentNo) {}
    private enum Use { PRODUCTION, SHIPMENT }

    public Result produce(PostingRequests.Production input) {
        var request = input.validated();
        lockInventory();
        var previous = mapper.production(request.requestId());
        if (previous != null) {
            boolean same = previous.itemId() == request.outputItemId()
                    && previous.lotNo().equals(request.outputLotNo())
                    && previous.quantity().compareTo(request.outputQuantity()) == 0
                    && sameLines(mapper.productionLines(previous.id()), request.lines());
            return replay(previous.documentNo(), same);
        }

        var output = mapper.outputItem(request.outputItemId());
        if (output == null) {
            throw ApiProblem.invalid("INVALID_ITEM", "产出品种须为已登记的半成品或成品");
        }
        verifyFinishedUnit(output.category(), output.unit());
        if ("件".equals(output.unit())) {
            requirePieces(request.outputQuantity(), "实产量");
        }
        if (inventory.countLot(request.outputLotNo()) > 0) {
            throw ApiProblem.conflict("LOT_NO_EXISTS", "产出批号已存在，请使用新批号");
        }
        var lines = consume(request.lines(), Use.PRODUCTION);
        long productionId = mapper.nextProductionId();
        String number = "SC-" + productionId;
        mapper.insertOutput(request);
        mapper.insertProduction(productionId, number, request);
        for (var line : lines) {
            mapper.insertInput(productionId, line);
        }
        return new Result(true, number);
    }

    public Result ship(PostingRequests.Shipment input) {
        var request = input.validated();
        lockInventory();
        var previous = mapper.shipment(request.requestId());
        if (previous != null) {
            boolean same = previous.storeId() == request.storeId()
                    && sameLines(mapper.shipmentLines(previous.id()), request.lines());
            return replay(previous.documentNo(), same);
        }

        if (mapper.countStore(request.storeId()) == 0) {
            throw ApiProblem.invalid("INVALID_STORE", "所选门店不存在");
        }
        var lines = consume(request.lines(), Use.SHIPMENT);
        long shipmentId = mapper.nextShipmentId();
        String number = "CK-" + shipmentId;
        mapper.insertShipment(shipmentId, number, request);
        for (var line : lines) {
            mapper.insertShipLine(shipmentId, line);
        }
        return new Result(true, number);
    }

    private List<PostingMapper.Detail> consume(List<PostingRequests.Line> requested, Use use) {
        var numbers = requested.stream().map(PostingRequests.Line::lotNo).distinct().toList();
        var byNumber = new HashMap<String, PostingMapper.Stock>();
        for (var stock : mapper.stock(numbers)) {
            byNumber.put(stock.lotNo(), stock);
        }

        var totals = new LinkedHashMap<Long, BigDecimal>();
        var rows = new ArrayList<PostingMapper.Detail>(requested.size());
        for (var line : requested) {
            var lot = byNumber.get(line.lotNo());
            if (lot == null) {
                throw ApiProblem.invalid("LOT_NOT_FOUND", "找不到批号 " + line.lotNo());
            }
            if (!"OPEN".equals(lot.status())) {
                throw ApiProblem.frozen(lot.lotNo(), mapper.firstRecallForLot(lot.id()));
            }
            if (use == Use.SHIPMENT && !"FINISHED".equals(lot.category())) {
                throw ApiProblem.invalid("INVALID_LOT_CATEGORY", "批号 " + lot.lotNo() + " 不是成品，无法出库");
            }
            if (use == Use.PRODUCTION && !"RAW".equals(lot.category()) && !"SEMI".equals(lot.category())) {
                throw ApiProblem.invalid("INVALID_LOT_CATEGORY", "投料批号 " + lot.lotNo() + " 须为原料或半成品");
            }
            verifyFinishedUnit(lot.category(), lot.unit());
            if (use == Use.SHIPMENT || "件".equals(lot.unit())) {
                requirePieces(line.quantity(), "批号 " + lot.lotNo() + " 的数量");
            }
            BigDecimal total = totals.merge(lot.id(), line.quantity(), BigDecimal::add);
            if (total.compareTo(lot.onHand()) > 0) {
                throw ApiProblem.conflict("INSUFFICIENT_STOCK", "批号 " + lot.lotNo() + " 的在仓量不足以满足本单合计用量");
            }
            rows.add(new PostingMapper.Detail(rows.size() + 1, lot.id(), line.quantity()));
        }
        // 批次只扣一次，下面返回的原始行保留各自实耗/实发数量及顺序。
        for (var demand : totals.entrySet()) {
            if (mapper.deduct(demand.getKey(), demand.getValue()) != 1) {
                throw new IllegalStateException("库存扣减与锁内读取的批次不一致");
            }
        }
        return rows;
    }

    private void lockInventory() {
        if (inventory.lockInventory() == null) {
            throw new IllegalStateException("库存过账锁缺失");
        }
    }

    private static void verifyFinishedUnit(String category, String unit) {
        if ("FINISHED".equals(category) && !"件".equals(unit)) {
            throw ApiProblem.invalid("INVALID_UNIT", "请核对成品品种，基本单位须为件");
        }
    }

    private static void requirePieces(BigDecimal quantity, String label) {
        if (quantity.stripTrailingZeros().scale() > 0) {
            throw ApiProblem.invalid("INVALID_QUANTITY", label + "按件计量，须为整数");
        }
    }

    private static boolean sameLines(List<PostingRequests.Line> original, List<PostingRequests.Line> submitted) {
        if (original.size() != submitted.size()) {
            return false;
        }
        for (int i = 0; i < original.size(); i++) {
            var recorded = original.get(i);
            var incoming = submitted.get(i);
            if (!recorded.lotNo().equals(incoming.lotNo()) || recorded.quantity().compareTo(incoming.quantity()) != 0) {
                return false;
            }
        }
        return true;
    }

    private static Result replay(String number, boolean same) {
        if (!same) {
            throw ApiProblem.conflict("REQUEST_ID_CONFLICT", "此请求号已用于内容不同的单据");
        }
        return new Result(false, number);
    }

}
