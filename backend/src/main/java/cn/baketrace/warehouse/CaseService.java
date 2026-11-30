package cn.baketrace.warehouse;

import java.time.LocalDateTime;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CaseService {
    private final CaseMapper mapper;
    private final TraceMapper lots;
    private final TraceService trace;

    public CaseService(CaseMapper mapper, TraceMapper lots, TraceService trace) {
        this.mapper = mapper;
        this.lots = lots;
        this.trace = trace;
    }

    public record ComplaintRequest(String lotNo, Long shipLineId, String description) {}
    public record ComplaintView(long id, String complaintNo, long storeId, String storeName, long lotId,
                                String lotNo, String itemName, Long shipLineId, String description, String createdBy,
                                LocalDateTime createdAt, List<CaseMapper.Match> matches) {}
    public record InvestigationView(long id, ComplaintView complaintA, ComplaintView complaintB,
                                    TraceService.Comparison comparison) {}
    public record Opened(boolean created, InvestigationView investigation) {}

    @Transactional(readOnly=true)
    public List<CaseMapper.Match> matches(long storeId, String number) {
        return mapper.matches(storeId, ReceiptRequest.requiredText(number, 64, "成品批号"));
    }

    @Transactional(isolation=Isolation.REPEATABLE_READ)
    public ComplaintView submit(long storeId, String username, ComplaintRequest request) {
        var description = ReceiptRequest.requiredText(request.description(), 500, "投诉描述");
        var number = ReceiptRequest.requiredText(request.lotNo(), 64, "投诉批号");
        var candidates = mapper.matches(storeId, number);
        if (candidates.isEmpty()) {
            throw ApiProblem.invalid("NO_STORE_SHIPMENT", "本店没有该成品批次的已过账出库明细");
        }
        Long line = request.shipLineId();
        if (line != null) {
            candidates = candidates.stream().filter(m -> m.shipLineId() == request.shipLineId()).toList();
            if (candidates.isEmpty()) {
                throw ApiProblem.invalid("INVALID_SHIP_LINE", "所选出库明细与本店或批号不符");
            }
        } else if (candidates.size() == 1) {
            line = candidates.get(0).shipLineId();
        }
        var key = new CaseMapper.GeneratedId();
        mapper.insertComplaint(key, storeId, lots.byNumber(number).id(), line, description, username);
        for (var match : candidates) mapper.addMatch(key.id, match.shipLineId());
        return view(mapper.complaint(key.id));
    }

    @Transactional(readOnly=true, isolation=Isolation.REPEATABLE_READ)
    public List<ComplaintView> complaints(Long storeId) {
        return mapper.complaints(storeId).stream().map(this::view).toList();
    }

    private ComplaintView view(CaseMapper.Complaint c) {
        return new ComplaintView(c.id(), "TS-" + c.id(), c.storeId(), c.storeName(), c.lotId(), c.lotNo(),
                c.itemName(), c.shipLineId(), c.description(), c.createdBy(), c.createdAt(), mapper.complaintMatches(c.id()));
    }

    @Transactional(isolation=Isolation.REPEATABLE_READ)
    public Opened open(Long a, Long b, String username) {
        if (a == null || b == null || a <= 0 || b <= 0 || a.equals(b)) {
            throw ApiProblem.invalid("INVALID_COMPLAINT_PAIR", "请选择两条不同成品批次的投诉");
        }
        long low = Math.min(a, b);
        long high = Math.max(a, b);
        // 顺序相反的同一对投诉也打开原调查。锁低编号投诉，避免两个同时创建的请求重复建案。
        if (mapper.lockComplaint(low) == null) throw missingComplaint();
        var first = mapper.complaint(low);
        var second = mapper.complaint(high);
        if (second == null) throw missingComplaint();
        if (first.lotId() == second.lotId()) {
            throw ApiProblem.invalid("SAME_LOT", "两条投诉须对应不同成品批次");
        }
        var existing = mapper.pair(low, high);
        if (existing != null) return new Opened(false, investigation(existing.id()));
        var key = new CaseMapper.GeneratedId();
        mapper.insertInvestigation(key, low, high, username);
        return new Opened(true, investigation(key.id));
    }

    private ApiProblem missingComplaint() {
        return ApiProblem.notFound("COMPLAINT_NOT_FOUND", "投诉单不存在，请重新选择");
    }

    @Transactional(readOnly=true, isolation=Isolation.REPEATABLE_READ)
    public InvestigationView investigation(long id) {
        var inv = mapper.investigation(id);
        if (inv == null) throw ApiProblem.notFound("INVESTIGATION_NOT_FOUND", "未找到这次调查");
        var a = view(mapper.complaint(inv.complaintAId()));
        var b = view(mapper.complaint(inv.complaintBId()));
        return new InvestigationView(id, a, b, trace.compare(a.lotNo(), b.lotNo()));
    }

    public List<CaseMapper.Investigation> investigations() {
        return mapper.investigations();
    }
}
