package cn.baketrace.warehouse;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class InventoryController {
    private final ReceiptService service;

    public InventoryController(ReceiptService service) {
        this.service = service;
    }

    @GetMapping("/items")
    public List<InventoryMapper.Item> items() {
        return service.items();
    }

    @GetMapping("/lots")
    public List<InventoryMapper.Lot> lots(@RequestParam String lotNo) {
        return service.lots(lotNo);
    }

    @PostMapping("/receipts")
    public ResponseEntity<ReceiptService.ReceiptView> receive(@RequestBody ReceiptRequest request) {
        var result = service.receive(request);
        return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK).body(result.receipt());
    }
}
