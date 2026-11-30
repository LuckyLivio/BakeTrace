package cn.baketrace.warehouse;

import java.util.List;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class InvestigationController {
    private final CaseService cases;
    private final TraceService trace;

    public InvestigationController(CaseService cases, TraceService trace) {
        this.cases = cases;
        this.trace = trace;
    }

    public record Pair(Long complaintAId, Long complaintBId) {}
    public record Selection(List<Long> rootLotIds) {}
    public record DirectSelection(String lotA, String lotB, List<Long> rootLotIds) {}

    @GetMapping("/complaints/matches")
    public List<CaseMapper.Match> matches(@RequestParam String lotNo, HttpSession session) {
        return cases.matches(SessionUser.require(session).storeId(), lotNo);
    }

    @PostMapping("/complaints")
    @ResponseStatus(HttpStatus.CREATED)
    public CaseService.ComplaintView complain(@RequestBody CaseService.ComplaintRequest request, HttpSession session) {
        var user = SessionUser.require(session);
        return cases.submit(user.storeId(), user.username(), request);
    }

    @GetMapping("/complaints")
    public List<CaseService.ComplaintView> complaints(HttpSession session) {
        var user = SessionUser.require(session);
        return cases.complaints("STORE".equals(user.role()) ? user.storeId() : null);
    }

    @PostMapping("/investigations")
    public ResponseEntity<CaseService.InvestigationView> open(@RequestBody Pair pair, HttpSession session) {
        var result = cases.open(pair.complaintAId(), pair.complaintBId(), SessionUser.require(session).username());
        return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK).body(result.investigation());
    }

    @GetMapping("/investigations")
    public List<CaseMapper.Investigation> investigations() {
        return cases.investigations();
    }

    @GetMapping("/investigations/{id}")
    public CaseService.InvestigationView investigation(@PathVariable long id) {
        return cases.investigation(id);
    }

    @GetMapping("/investigations/compare")
    public TraceService.Comparison compare(@RequestParam String lotA, @RequestParam String lotB) {
        return trace.compare(lotA, lotB);
    }

    @PostMapping("/investigations/{id}/preview")
    public TraceService.Preview preview(@PathVariable long id, @RequestBody Selection selection) {
        return trace.preview(id, selection.rootLotIds());
    }

    @PostMapping("/investigations/compare/preview")
    public TraceService.Preview directPreview(@RequestBody DirectSelection selection) {
        return trace.preview(selection.lotA(), selection.lotB(), selection.rootLotIds());
    }
}
