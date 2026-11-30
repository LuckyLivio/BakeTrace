<script setup>
import { documentHref } from './navigation.js'
defineProps({
  edges: { type: Array, required: true },
  root: Object,
  from: String,
  compact: Boolean
})
</script>
<template>
  <div class="trace-path" :class="{ 'compact-path': compact, 'long-path': edges.length > 2 }">
    <div class="trace-sequence">
      <div class="trace-node" :data-lot-id="edges[0]?.inputLotId || root?.id">
        <strong>{{ edges[0]?.inputLotNo || root?.lotNo }}</strong>
        <span>{{ edges[0]?.inputItemName || root?.itemName }}</span>
      </div>
      <template v-for="edge in edges" :key="edge.documentNo + '/' + edge.lineNo">
        <a class="trace-edge" :href="documentHref('production',edge.documentNo,edge.lineNo,from)"
           :data-input-id="edge.inputLotId" :data-output-id="edge.outputLotId" :data-line="edge.lineNo"
           :aria-label="edge.inputLotNo + ' 到 ' + edge.outputLotNo + '，生产单 ' + edge.documentNo + ' 第' + edge.lineNo + '行，实耗 ' + edge.quantity + ' ' + edge.unit">
          <span class="edge-reference">{{ edge.documentNo }} / 第{{ edge.lineNo }}行</span>
          <i class="edge-arrow" aria-hidden="true"></i>
          <span class="edge-amount">{{ edge.quantity }} {{ edge.unit }}</span>
        </a>
        <div class="trace-node" :data-lot-id="edge.outputLotId">
          <strong>{{ edge.outputLotNo }}</strong><span>{{ edge.outputItemName }}</span>
        </div>
      </template>
    </div>
  </div>
</template>
<style scoped>
.trace-path { min-width: 0; container: trace / inline-size; }
.trace-sequence { display: flex; align-items: center; gap: 9px; }
.trace-node { display: grid; gap: 2px; flex: 1 1 0; min-width: 0; }
.trace-node strong, .trace-node span, .edge-reference, .edge-amount { overflow-wrap: anywhere; }
.trace-node strong { font-size: clamp(17px,1.55vw,23px); line-height: 1.15; font-weight: 730; font-variant-numeric: tabular-nums; }
.trace-node span { color: #475367; font-size: 14px; line-height: 1.35; }
.trace-edge { flex: 1.35 1 0; min-width: 0; display: grid; gap: 4px; align-items: center; text-align: center; text-decoration: none; }
.edge-reference { font-size: 13px; line-height: 1.2; text-decoration: underline; text-underline-offset: 3px; }
.edge-amount { color: #445368; font-size: 13px; line-height: 1.15; }
.edge-arrow { display: block; position: relative; width: 100%; height: 1px; background: #7187b5; }
.edge-arrow::after { content:''; position: absolute; right: 0; top: 50%; width: 6px; height: 6px; border: solid #5471ac; border-width: 1px 1px 0 0; transform: translateY(-50%) rotate(45deg); }
.compact-path .trace-sequence { gap: 7px; }
.compact-path .trace-node strong { font-size: 16px; }
.compact-path .trace-node span, .compact-path .edge-amount { font-size: 13px; }
.long-path .trace-sequence { flex-wrap: wrap; }
.long-path .trace-node, .long-path .trace-edge { flex-basis: max(70px, 8%); }
@container trace (max-width: 570px) {
  .trace-sequence:has(> :nth-child(5)) { display: grid; grid-template-columns: minmax(0,1fr); gap: 5px; }
  .trace-sequence:has(> :nth-child(5)) .trace-node { display: flex; flex-wrap: wrap; align-items: baseline; gap: 6px; }
  .trace-sequence:has(> :nth-child(5)) .trace-edge { display: flex; position: relative; min-height: 30px; padding-left: 19px; text-align: left; flex-wrap: wrap; gap: 2px 8px; }
  .trace-sequence:has(> :nth-child(5)) .edge-arrow { position:absolute; left:5px; width:1px; height:100%; }
  .trace-sequence:has(> :nth-child(5)) .edge-arrow::after { right:auto; top:auto; bottom:0; left:50%; transform:translateX(-50%) rotate(135deg); }
}
@media (max-width: 690px) {
  .trace-node strong { font-size: 18px; max-width: 100%; word-break: normal; }
  .trace-path .trace-sequence { display: grid; grid-template-columns: minmax(0,1fr); gap: 6px; }
  .trace-path .trace-node { display:flex; flex-wrap:wrap; align-items:baseline; gap: 6px; }
  .trace-path .trace-edge { display:flex; position:relative; padding-left:19px; min-height:30px; flex-wrap:wrap; gap:2px 8px; }
  .trace-path .edge-arrow { position:absolute; left:5px; width:1px; height:100%; }
  .trace-path .edge-arrow::after { right:auto; top:auto; bottom:0; left:50%; transform:translateX(-50%) rotate(135deg); }
}
</style>
