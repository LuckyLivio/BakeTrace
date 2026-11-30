<script setup>
import { computed, onActivated, ref, watch } from 'vue'
import { requestJson } from './api.js'
import { categoryLabels, recallHref } from './navigation.js'
import { quantity, sum } from './quantity.js'
const props = defineProps({number:String,role:String})
const entries = ref([]), detail = ref(null), error = ref(''), busy = ref(false)
let sequence = 0
async function load() {
  const attempt = ++sequence
  busy.value = true; error.value = ''; detail.value = null
  try {
    const data = await requestJson('/api/recalls' + (props.number ? '/' + encodeURIComponent(props.number) : ''))
    if (attempt === sequence) { if (props.number) detail.value = data; else entries.value = data }
  } catch (e) { if (attempt === sequence) error.value = e.message }
  finally { if (attempt === sequence) busy.value = false }
}
onActivated(load)
watch(() => props.number, load)
const finishedSummary = computed(() => {
  const units = new Map()
  for (const lot of detail.value?.lots || []) {
    if (lot.category !== 'FINISHED') continue
    if (!units.has(lot.unit)) units.set(lot.unit, [])
    units.get(lot.unit).push(lot.frozenQuantity)
  }
  return [...units].map(([unit, amounts]) => sum(amounts) + ' ' + unit).join('、') || '0 件'
})
</script>
<template>
  <section v-if="error" class="panel notice error" role="alert">{{ error }} <button class="text-button" @click="load">重试</button></section>
  <p v-else-if="busy" class="loading" role="status">正在读取召回记录…</p>
  <section v-else-if="!number" class="panel">
    <div class="panel-heading"><h2>已确认召回</h2><button class="secondary compact" @click="load">刷新</button></div>
    <p v-if="!entries.length" class="empty-note">暂无已确认的召回。</p>
    <div v-else class="table-viewport"><table class="line-table"><thead><tr><th>召回单号</th><th>调查</th><th>核实理由</th><th>确认人</th></tr></thead><tbody>
      <tr v-for="r in entries" :key="r.recallNo"><td><a :href="recallHref(r.recallNo)">{{ r.recallNo }}</a></td><td>{{ r.investigationId }}</td><td>{{ r.reason }}</td><td>{{ r.confirmedBy }}</td></tr>
    </tbody></table></div>
  </section>
  <template v-else-if="detail">
    <section class="panel recall-summary">
      <h2 data-testid="recall-no">{{ detail.recallNo }}</h2>
      <div class="summary-strip">
        <div><span>核实源头</span><strong>{{ detail.roots.map(r => r.lotNo).join('、') }}</strong></div>
        <div class="frozen-metric"><span>成品冻结</span><strong>{{ finishedSummary }}</strong></div>
        <div><span>门店应核查</span><strong>{{ sum(detail.tasks.map(t => t.totalExpected)) }} 件</strong></div>
      </div>
      <p>核实理由：{{ detail.reason }}</p><p class="muted">确认人 {{ detail.confirmedBy }} · {{ detail.createdAt?.replace('T',' ') }} · <a v-if="role === 'QUALITY'" :href="'#/investigation/'+ detail.investigationId">调查 {{ detail.investigationId }}</a><span v-else>调查 {{ detail.investigationId }}</span></p>
    </section>
    <div class="recall-columns">
      <section class="panel"><h2>仓库冻结清单</h2>
        <table class="line-table"><thead><tr><th>批号</th><th>品种 / 类别</th><th><span class="freeze-tag">冻结数量</span></th></tr></thead><tbody><tr v-for="lot in detail.lots" :key="lot.lotId"><td>{{ lot.lotNo }}</td><td>{{ lot.itemName }} · {{ categoryLabels[lot.category] }}</td><td class="frozen-quantity">{{ quantity(lot.frozenQuantity) }} {{ lot.unit }}</td></tr></tbody></table>
      </section>
      <section class="panel"><h2>门店核查任务</h2><p v-if="!detail.tasks.length" class="empty-note">受影响成品尚无已发货记录。</p>
        <div v-if="detail.tasks.length" class="task-groups"><article v-for="task in detail.tasks" :key="task.id" class="task-group"><h3>{{ task.storeName }} · {{ quantity(task.totalExpected) }} 件 <small>{{ task.status === 'COMPLETED' ? '已回执' : '待核查' }}</small></h3>
          <table class="line-table"><thead><tr><th>成品批号</th><th>应核查</th><th v-if="task.status === 'COMPLETED'">实收 / 尚存 / 已售</th></tr></thead><tbody><tr v-for="line in task.lines" :key="line.lotId"><td>{{ line.lotNo }}</td><td>{{ quantity(line.expected) }} 件</td><td v-if="task.status === 'COMPLETED'">{{ quantity(line.received) }} / {{ quantity(line.remaining) }} / {{ quantity(line.sold) }} 件<span v-if="line.note"> · {{ line.note }}</span></td></tr></tbody></table>
        </article></div>
      </section>
    </div>
  </template>
</template>
