package cn.baketrace.warehouse;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class PostingController {
    private final PostingService service;

    public PostingController(PostingService service) {
        this.service = service;
    }

    record Acknowledgement(String documentNo) {}

    @PostMapping("/productions")
    public ResponseEntity<Acknowledgement> produce(@RequestBody PostingRequests.Production request) {
        return response(service.produce(request));
    }

    @PostMapping("/shipments")
    public ResponseEntity<Acknowledgement> ship(@RequestBody PostingRequests.Shipment request) {
        return response(service.ship(request));
    }

    private static ResponseEntity<Acknowledgement> response(PostingService.Result result) {
        return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK)
                .body(new Acknowledgement(result.documentNo()));
    }
}
