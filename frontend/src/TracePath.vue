<script setup>
import { documentHref } from './navigation.js'
defineProps({ edges: { type: Array, required: true }, root: { type: String, default: '' } })
</script>
<template>
  <div class="trace-path">
    <div class="trace-chain"><b>{{ edges[0]?.inputLotNo || root }}</b><template v-for="edge in edges" :key="edge.documentNo + '/' + edge.lineNo"><span aria-hidden="true">→</span><b>{{ edge.outputLotNo }}</b></template></div>
    <div v-if="edges.length" class="edge-docs">
      <a v-for="edge in edges" :key="edge.documentNo + '/' + edge.lineNo" :href="documentHref('production', edge.documentNo, edge.lineNo)"
         :title="edge.inputLotNo + ' → ' + edge.outputLotNo">{{ edge.documentNo }} / 第{{ edge.lineNo }}行 · {{ edge.quantity }} {{ edge.unit }}</a>
    </div>
  </div>
</template>
