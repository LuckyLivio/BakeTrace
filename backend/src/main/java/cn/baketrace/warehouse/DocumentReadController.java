package cn.baketrace.warehouse;

import java.util.List;

import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class DocumentReadController {
    private final DocumentReadMapper mapper;

    public DocumentReadController(DocumentReadMapper mapper) {
        this.mapper = mapper;
    }

    sealed interface DocumentView {
        String documentNo();
        String type();
        List<DocumentReadMapper.Line> lines();
    }
    record ReceiptView(String documentNo, String type, String sourceRef,
                       List<DocumentReadMapper.Line> lines) implements DocumentView {}
    record ProductionView(String documentNo, String type, String outputLotNo, String outputItemName,
                          String outputQuantity, String outputUnit,
                          List<DocumentReadMapper.Line> lines) implements DocumentView {}
    record ShipmentView(String documentNo, String type, String storeName,
                        List<DocumentReadMapper.Line> lines) implements DocumentView {}

    @GetMapping("/output-items")
    public List<DocumentReadMapper.OutputItem> outputItems() {
        return mapper.outputItems();
    }

    @GetMapping("/stores")
    public List<DocumentReadMapper.Store> stores() {
        return mapper.stores();
    }

    @Transactional(readOnly = true)
    @GetMapping("/documents/{type}/{no}")
    public DocumentView document(@PathVariable String type, @PathVariable String no) {
        String documentNo = ReceiptRequest.requiredText(no, 64, "单号");
        return switch (type) {
            case "receipt" -> {
                var receipt = requireDocument(mapper.receipt(documentNo));
                var line = new DocumentReadMapper.Line(1, receipt.lotNo(), receipt.itemName(),
                        receipt.quantity(), receipt.unit());
                yield new ReceiptView(receipt.documentNo(), type, receipt.sourceRef(), List.of(line));
            }
            case "production" -> {
                var production = requireDocument(mapper.production(documentNo));
                yield new ProductionView(production.documentNo(), type, production.lotNo(), production.itemName(),
                        production.quantity().stripTrailingZeros().toPlainString(), production.unit(),
                        mapper.inputLines(production.id()));
            }
            case "shipment" -> {
                var shipment = requireDocument(mapper.shipment(documentNo));
                yield new ShipmentView(shipment.documentNo(), type, shipment.storeName(),
                        mapper.shipmentLines(shipment.id()));
            }
            default -> throw ApiProblem.invalid("INVALID_DOCUMENT_TYPE", "单据类型须为入库、生产或出库");
        };
    }

    private static <T> T requireDocument(T document) {
        if (document == null) {
            throw ApiProblem.notFound("DOCUMENT_NOT_FOUND", "未找到这张单据，请核对类型和单号");
        }
        return document;
    }
}
