package cn.baketrace.warehouse;

import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TraceService {
    private final TraceMapper mapper;
    private final CaseMapper cases;

    public TraceService(TraceMapper mapper, CaseMapper cases) {
        this.mapper = mapper;
        this.cases = cases;
    }

    public record Evidence(TraceMapper.Lot lot, List<List<TraceMapper.Edge>> paths) {}
    public record Common(TraceMapper.Lot lot, List<List<TraceMapper.Edge>> pathsA, List<List<TraceMapper.Edge>> pathsB) {}
    public record Comparison(TraceMapper.Lot lotA, TraceMapper.Lot lotB, List<Evidence> ancestorsA,
                             List<Evidence> ancestorsB, List<Common> common) {}
    public record Preview(List<Long> rootLotIds, List<Evidence> affected, List<TraceMapper.StoreQuantity> stores) {}

    @Transactional(readOnly=true, isolation=Isolation.REPEATABLE_READ)
    public Comparison compare(String numberA, String numberB) {
        var a = finished(numberA);
        var b = finished(numberB);
        if (a.id() == b.id()) {
            throw ApiProblem.invalid("SAME_LOT", "请选择两个不同的成品批次");
        }
        var graph = load(List.of(a.id(), b.id()), Direction.UP);
        var fromA = graph.paths(List.of(a.id()));
        var fromB = graph.paths(List.of(b.id()));
        var common = new ArrayList<Common>();
        for (long id : fromA.keySet()) {
            if (fromB.containsKey(id)) {
                common.add(new Common(graph.lots.get(id), fromA.get(id), fromB.get(id)));
            }
        }
        return new Comparison(a, b, graph.evidence(fromA), graph.evidence(fromB), common);
    }

    @Transactional(readOnly=true, isolation=Isolation.REPEATABLE_READ)
    public Preview preview(long investigationId, List<Long> roots) {
        var pair = caseLots(investigationId);
        return preview(pair.get(0), pair.get(1), roots);
    }

    @Transactional(readOnly=true, isolation=Isolation.REPEATABLE_READ)
    public Preview preview(String numberA, String numberB, List<Long> roots) {
        var selected = selectedRoots(compare(numberA, numberB), roots);
        var graph = load(selected, Direction.DOWN);
        return new Preview(List.copyOf(selected), graph.evidence(graph.paths(selected)),
                mapper.storeQuantities(graph.lots.keySet()));
    }

    // 调用者先持有 inventory_guard。复算读同一写事务，不采用之前预览的仓余、任务量或批次清单。
    @Transactional(propagation=Propagation.MANDATORY)
    public Set<Long> recheck(long investigationId, List<Long> rootIds) {
        var pair = caseLots(investigationId);
        var selected = selectedRoots(compare(pair.get(0), pair.get(1)), rootIds);
        return new LinkedHashSet<>(load(selected, Direction.DOWN).lots.keySet());
    }

    private List<String> caseLots(long investigationId) {
        var inv = cases.investigation(investigationId);
        if (inv == null) {
            throw ApiProblem.notFound("INVESTIGATION_NOT_FOUND", "未找到这次调查");
        }
        return List.of(cases.complaint(inv.complaintAId()).lotNo(), cases.complaint(inv.complaintBId()).lotNo());
    }

    private Set<Long> selectedRoots(Comparison comparison, List<Long> roots) {
        if (roots == null || roots.isEmpty()) {
            throw ApiProblem.invalid("INVALID_ROOTS", "请勾选至少一个已核实的共同原料批次");
        }
        var selected = new LinkedHashSet<>(roots);
        var commonIds = new HashSet<Long>();
        for (var row : comparison.common()) {
            commonIds.add(row.lot().id());
        }
        if (selected.size() != roots.size() || !commonIds.containsAll(selected)) {
            throw ApiProblem.invalid("INVALID_ROOTS", "所选批次须是本次调查的不重复共同原料");
        }
        return selected;
    }

    private TraceMapper.Lot finished(String number) {
        var lot = mapper.byNumber(ReceiptRequest.requiredText(number, 64, "成品批号"));
        if (lot == null) {
            throw ApiProblem.notFound("LOT_NOT_FOUND", "找不到批号 " + number);
        }
        if (!"FINISHED".equals(lot.category())) {
            throw ApiProblem.invalid("INVALID_LOT_CATEGORY", "批号 " + number + " 须为成品");
        }
        return lot;
    }

    private enum Direction { UP, DOWN }

    // 同一层一次读取；同一节点被多条路径命中时，其原始生产单明细只查询一次。
    private Graph load(Collection<Long> seeds, Direction direction) {
        var graph = new Graph(direction);
        Set<Long> frontier = new LinkedHashSet<>(seeds);
        while (!frontier.isEmpty()) {
            var lots = mapper.lots(frontier);
            if (lots.size() != frontier.size()) {
                throw ApiProblem.conflict("TRACE_SOURCE_MISSING", "追溯涉及的批次不存在");
            }
            var query = new ArrayList<Long>();
            for (var lot : lots) {
                graph.lots.put(lot.id(), lot);
                if (direction == Direction.DOWN || !"RAW".equals(lot.category())) {
                    query.add(lot.id());
                } else if (lot.receiptNo() == null) {
                    throw ApiProblem.conflict("TRACE_SOURCE_MISSING", "原料批次 " + lot.lotNo() + " 缺少入库单");
                }
            }
            var next = new LinkedHashSet<Long>();
            if (!query.isEmpty()) {
                var edges = direction == Direction.UP ? mapper.inputs(query) : mapper.outputs(query);
                for (var edge : edges) {
                    long from = direction == Direction.UP ? edge.outputLotId() : edge.inputLotId();
                    graph.links.computeIfAbsent(from, unused -> new ArrayList<>()).add(edge);
                    next.add(graph.to(edge));
                }
                if (direction == Direction.UP) {
                    for (long id : query) {
                        if (!graph.links.containsKey(id)) {
                            throw ApiProblem.conflict("TRACE_SOURCE_MISSING",
                                    "批次 " + graph.lots.get(id).lotNo() + " 缺少实际生产投料明细");
                        }
                    }
                }
            }
            next.removeAll(graph.lots.keySet());
            frontier = next;
        }
        graph.checkAcyclic();
        return graph;
    }

    private static class Graph {
        final Direction direction;
        final Map<Long, TraceMapper.Lot> lots = new LinkedHashMap<>();
        final Map<Long, List<TraceMapper.Edge>> links = new HashMap<>();

        Graph(Direction direction) { this.direction = direction; }

        long to(TraceMapper.Edge edge) {
            return direction == Direction.UP ? edge.inputLotId() : edge.outputLotId();
        }

        // 拓扑检查也覆盖同批多行形成的平行边。异常环令预览和确认同时失败。
        void checkAcyclic() {
            var indegree = new HashMap<Long, Integer>();
            for (var outgoing : links.values()) {
                for (var edge : outgoing) {
                    indegree.merge(to(edge), 1, Integer::sum);
                }
            }
            var ready = new ArrayDeque<Long>();
            for (long id : lots.keySet()) {
                if (!indegree.containsKey(id)) ready.add(id);
            }
            int visited = 0;
            while (!ready.isEmpty()) {
                visited++;
                for (var edge : links.getOrDefault(ready.remove(), List.of())) {
                    long id = to(edge);
                    if (indegree.merge(id, -1, Integer::sum) == 0) ready.add(id);
                }
            }
            if (visited != lots.size()) {
                throw ApiProblem.conflict("TRACE_CYCLE", "投料单据中存在循环，请先核对批次关系");
            }
        }

        record Step(long lotId, List<TraceMapper.Edge> edges) {}

        Map<Long, List<List<TraceMapper.Edge>>> paths(Collection<Long> seeds) {
            var result = new LinkedHashMap<Long, List<List<TraceMapper.Edge>>>();
            var pending = new ArrayDeque<Step>();
            for (long id : seeds) pending.add(new Step(id, List.of()));
            while (!pending.isEmpty()) {
                var step = pending.remove();
                if (direction == Direction.DOWN || "RAW".equals(lots.get(step.lotId()).category())) {
                    var ordered = new ArrayList<>(step.edges());
                    if (direction == Direction.UP) Collections.reverse(ordered);
                    result.computeIfAbsent(step.lotId(), unused -> new ArrayList<>()).add(ordered);
                }
                for (var edge : links.getOrDefault(step.lotId(), List.of())) {
                    var path = new ArrayList<>(step.edges());
                    path.add(edge);
                    pending.add(new Step(to(edge), path));
                }
            }
            return result;
        }

        List<Evidence> evidence(Map<Long, List<List<TraceMapper.Edge>>> paths) {
            return paths.entrySet().stream().map(e -> new Evidence(lots.get(e.getKey()), e.getValue())).toList();
        }
    }
}
