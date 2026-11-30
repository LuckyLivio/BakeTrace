package cn.baketrace.warehouse;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReceiptService {
    private final InventoryMapper mapper;

    public ReceiptService(InventoryMapper mapper) {
        this.mapper = mapper;
    }

    record ReceiptView(String receiptNo, String lotNo, String unit) {}
    record Result(boolean created, ReceiptView receipt) {}

    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public Result receive(ReceiptRequest input) {
        ReceiptRequest request = input.validated();
        if (mapper.lockInventory() == null) {
            throw new IllegalStateException("库存过账锁缺失");
        }
        InventoryMapper.PostedReceipt previous = mapper.receiptForRequest(request.requestId());
        if (previous != null) {
            if (!previous.matches(request)) {
                throw ApiProblem.conflict("REQUEST_ID_CONFLICT", "此请求号已用于不同内容的入库单");
            }
            return result(false, previous);
        }
        if (mapper.findRawItem(request.itemId()) == null) {
            throw ApiProblem.invalid("INVALID_ITEM", "所选原料品种不存在");
        }
        if (mapper.countLot(request.lotNo()) > 0) {
            throw ApiProblem.conflict("LOT_NO_EXISTS", "原料批号已存在，请核对原入库记录");
        }
        mapper.insertLot(request);
        if (mapper.insertReceipt(request) != 1) {
            throw new IllegalStateException("批次未能生成入库单");
        }
        return result(true, mapper.receiptForRequest(request.requestId()));
    }

    private Result result(boolean created, InventoryMapper.PostedReceipt row) {
        return new Result(created, new ReceiptView(row.receiptNo(), row.lotNo(), row.unit()));
    }

    public List<InventoryMapper.Item> items() {
        return mapper.listItems();
    }

    public List<InventoryMapper.Lot> lots(String lotNo) {
        return mapper.findLot(ReceiptRequest.requiredText(lotNo, 64, "原料批号"));
    }
}
