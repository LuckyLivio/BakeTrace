<script setup>
import { computed, onMounted, ref, watch } from 'vue'
import { postJson, requestJson } from './api.js'
import { categoryLabels, documentHref, recallHref } from './navigation.js'
import TracePath from './TracePath.vue'

const props = defineProps({ number: String })
const complaints = ref([])
const cases = ref([])
const mode = ref('complaints')
const aId = ref(''), bId = ref(''), lotA = ref(''), lotB = ref('')
const complaintA = computed(() => complaints.value.find(c => c.id === aId.value))
const complaintB = computed(() => complaints.value.find(c => c.id === bId.value))
const record = ref(null), comparison = ref(null), rootIds = ref([])
const preview = ref(null), focusedId = ref(''), reason = ref(''), confirmed = ref('')
const error = ref(''), previewError = ref(''), confirmError = ref('')
const preparing = ref(false), tracing = ref(false), confirming = ref(false)
let previewVersion = 0, searchVersion = 0
let loadingRecord = false

function clearSearch() {
  if (loadingRecord) return
  searchVersion++
  previewVersion++
  record.value = null; comparison.value = null; rootIds.value = []
  preview.value = null; focusedId.value = ''; confirmed.value = ''; reason.value = ''
  error.value = ''; previewError.value = ''; confirmError.value = ''
  preparing.value = false; tracing.value = false
}
watch(aId, () => { lotA.value = complaintA.value?.lotNo || '' }, { flush: 'sync' })
watch(bId, () => { lotB.value = complaintB.value?.lotNo || '' }, { flush: 'sync' })
watch([mode, aId, bId, lotA, lotB], clearSearch, { flush: 'sync' })

async function loadChoices() {
  try {
    const [all, investigations] = await Promise.all([requestJson('/api/complaints'), requestJson('/api/investigations')])
    complaints.value = all
    cases.value = investigations
    if (!aId.value && !bId.value && all.length) {
      aId.value = all[0].id
      bId.value = all.find(other => other.lotId !== all[0].lotId)?.id || ''
    }
  } catch (e) { error.value = e.message }
}

function showCase(result) {
  loadingRecord = true
  mode.value = 'complaints'
  aId.value = result.complaintA.id; bId.value = result.complaintB.id
  lotA.value = result.complaintA.lotNo; lotB.value = result.complaintB.lotNo
  loadingRecord = false
  record.value = result
  comparison.value = result.comparison
}
async function openSaved(id) {
  if (!id) return
  clearSearch()
  const attempt = searchVersion
  preparing.value = true
  try {
    const result = await requestJson('/api/investigations/' + encodeURIComponent(id))
    if (attempt !== searchVersion) return
    showCase(result)
    const recalls = await requestJson('/api/recalls')
    if (record.value?.id === result.id) confirmed.value = recalls.find(r => r.investigationId === result.id)?.recallNo || ''
  } catch (e) { if (attempt === searchVersion) error.value = e.message }
  finally { if (attempt === searchVersion) preparing.value = false }
}
onMounted(async () => {
  await loadChoices()
  if (props.number || cases.value.length) { await openSaved(props.number || cases.value[0].id); return }
  if (!complaintA.value || !complaintB.value) return
  const attempt = searchVersion
  try {
    const data = await requestJson('/api/investigations/compare?' + new URLSearchParams({lotA:lotA.value,lotB:lotB.value}))
    if (attempt === searchVersion) comparison.value = data
  } catch (e) { if (attempt === searchVersion) error.value = e.message }
})
watch(() => props.number, id => { if (id) openSaved(id) })

async function investigate() {
  if (preparing.value || confirming.value) return
  clearSearch()
  const a = lotA.value.trim(), b = lotB.value.trim()
  if (!a || !b || a === b) { error.value = '请填写两个不同的成品批号。'; return }
  if (mode.value === 'complaints') {
    if (!complaintA.value || !complaintB.value || aId.value === bId.value) { error.value = '请选择两条不同的门店投诉。'; return }
    if (a !== complaintA.value.lotNo || b !== complaintB.value.lotNo) { error.value = '输入批号与所选投诉不一致，请核对原记录。'; return }
    const existing = cases.value.find(c => [c.complaintAId,c.complaintBId].includes(aId.value) && [c.complaintAId,c.complaintBId].includes(bId.value))
    if (existing) { await openSaved(existing.id); return }
  }
  preparing.value = true
  const attempt = searchVersion
  try {
    if (mode.value === 'complaints') {
      const result = await postJson('/api/investigations', {complaintAId:aId.value, complaintBId:bId.value})
      if (attempt !== searchVersion) return
      showCase(result)
      cases.value.unshift({id:result.id,complaintAId:aId.value,complaintBId:bId.value})
    } else {
      const data = await requestJson('/api/investigations/compare?' + new URLSearchParams({lotA:a,lotB:b}))
      if (attempt === searchVersion) comparison.value = data
    }
  } catch (e) { if (attempt === searchVersion) error.value = e.message }
  finally { if (attempt === searchVersion) preparing.value = false }
}

async function updatePreview() {
  const attempt = ++previewVersion
  preview.value = null; focusedId.value = ''; previewError.value = ''; confirmError.value = ''
  if (!comparison.value || !rootIds.value.length) { tracing.value = false; return }
  tracing.value = true
  try {
    const raw = record.value
      ? await postJson('/api/investigations/' + record.value.id + '/preview', {rootLotIds:rootIds.value})
      : await postJson('/api/investigations/compare/preview', {lotA:lotA.value.trim(),lotB:lotB.value.trim(),rootLotIds:rootIds.value})
    if (attempt === previewVersion) preview.value = raw
  } catch (e) { if (attempt === previewVersion) previewError.value = e.message }
  finally { if (attempt === previewVersion) tracing.value = false }
}
watch(rootIds, updatePreview)
const affected = computed(() => [...(preview.value?.affected || [])].sort((a,b) => depth(b) - depth(a) || a.lot.lotNo.localeCompare(b.lot.lotNo)))
function depth(entry) { return entry.paths.reduce((max,p) => Math.max(max,p.length),0) }
const focus = computed(() => affected.value.find(entry => entry.lot.id === focusedId.value) || affected.value[0])
async function confirmRecall() {
  if (mode.value !== 'complaints' || !preview.value || !rootIds.value.length || confirming.value || confirmed.value) return
  if (!reason.value.trim()) { confirmError.value = '请填写核实理由后再确认召回。'; return }
  confirming.value = true; confirmError.value = ''
  try {
    if (!record.value) {
      const investigation = await postJson('/api/investigations', {complaintAId:aId.value,complaintBId:bId.value})
      showCase(investigation)
      cases.value.unshift({id:investigation.id,complaintAId:aId.value,complaintBId:bId.value})
    }
    const result = await postJson('/api/recalls', {investigationId:record.value.id,rootIds:rootIds.value,reason:reason.value.trim()})
    confirmed.value = result.recallNo
  } catch (e) { confirmError.value = e.message }
  finally { confirming.value = false }
}
</script>
<template>
  <section class="panel case-input">
    <div class="case-tools">
      <div class="mode-switch" aria-label="调查方式">
        <button type="button" :aria-pressed="mode === 'complaints'" :disabled="confirming" @click="mode = 'complaints'">关联投诉</button>
        <button type="button" :aria-pressed="mode === 'lots'" :disabled="confirming" @click="mode = 'lots'">直接比较批号</button>
      </div>
      <select v-if="cases.length" aria-label="打开已保存调查" :disabled="confirming" @change="openSaved($event.target.value); $event.target.selectedIndex=0">
        <option value="">打开已保存调查</option><option v-for="c in cases" :value="c.id" :key="c.id">调查 {{ c.id }} · 投诉 {{ c.complaintAId }} / {{ c.complaintBId }}</option>
      </select>
    </div>
    <form novalidate @submit.prevent="investigate">
      <fieldset :disabled="confirming || preparing" class="case-pair">
        <section v-for="side in ['a','b']" :key="side" class="complaint-side">
          <div v-if="mode === 'complaints'" class="pair-item">
            <label :for="'complaint-' + side">{{ side === 'a' ? '投诉甲' : '投诉乙' }}</label>
            <select :id="'complaint-' + side" :value="side === 'a' ? aId : bId" @change="side === 'a' ? aId = Number($event.target.value) : bId = Number($event.target.value)">
              <option value="">选择门店投诉</option>
              <option v-for="c in complaints" :key="c.id" :value="c.id">{{ c.storeName }} · {{ c.itemName }} · {{ c.lotNo }}（{{ c.complaintNo || c.id }}）</option>
            </select>
          </div>
          <div class="pair-lot"><label :for="'lot-' + side">{{ mode === 'complaints' ? '核对批号' : side === 'a' ? '成品批号甲' : '成品批号乙' }}</label>
            <input :id="'lot-' + side" :value="side === 'a' ? lotA : lotB" @input="side === 'a' ? lotA = $event.target.value : lotB = $event.target.value" placeholder="输入或扫描批号" autocomplete="off" />
          </div>
          <div v-if="mode === 'complaints' && (side === 'a' ? complaintA : complaintB)" class="complaint-evidence">
            <span>{{ (side === 'a' ? complaintA : complaintB).description }}</span>
            <a v-for="m in (side === 'a' ? complaintA : complaintB).matches" :key="m.shipLineId" :href="documentHref('shipment',m.documentNo,m.lineNo)">{{ m.documentNo }} / 第{{ m.lineNo }}行</a>
          </div>
        </section>
      </fieldset>
      <div class="case-go"><button class="primary compact" data-testid="investigate" :disabled="preparing || confirming">{{ preparing ? '查询中…' : mode === 'complaints' ? '调查共同原料' : '比较批号' }}</button>
        <span v-if="record" class="muted">调查 {{ record.id }}</span>
        <span v-if="mode === 'lots'" class="muted">直接比较可预览影响范围，确认召回需关联门店投诉。</span>
      </div>
      <p v-if="error" class="notice error" role="alert">{{ error }}</p>
    </form>
  </section>
  <div v-if="comparison" class="evidence-grid">
    <section class="panel roots">
      <h2>共同原料批次 <span class="count">{{ comparison.common.length }}</span></h2>
      <p v-if="!comparison.common.length" class="empty-note">未找到共同原料批次。</p>
      <article v-for="c in comparison.common" :key="c.lot.id" class="root-card">
        <label class="root-choice"><input type="checkbox" :value="c.lot.id" v-model="rootIds" :disabled="confirming" :data-testid="'root-' + c.lot.lotNo" /> <strong>{{ c.lot.lotNo }}</strong> {{ c.lot.itemName }}</label>
        <a v-if="c.lot.receiptNo" class="source-link" :href="documentHref('receipt',c.lot.receiptNo)">入库单 {{ c.lot.receiptNo }}</a>
        <div v-for="side in ['甲','乙']" class="side-paths" :key="side"><span>{{ side }}侧证据</span>
          <TracePath v-for="(p,i) in (side === '甲' ? c.pathsA : c.pathsB)" :key="i" :edges="p" />
        </div>
      </article>
      <details class="ancestors"><summary>查看两侧全部原料来源</summary>
        <section v-for="side in ['甲','乙']" :key="side"><h3>{{ side }}侧 · {{ side === '甲' ? lotA : lotB }}</h3>
          <article v-for="entry in (side === '甲' ? comparison.ancestorsA : comparison.ancestorsB)" :key="entry.lot.id">
            <strong>{{ entry.lot.itemName }} · {{ entry.lot.lotNo }}</strong>
            <a v-if="entry.lot.receiptNo" :href="documentHref('receipt',entry.lot.receiptNo)">{{ entry.lot.receiptNo }}</a>
            <TracePath v-for="(p,i) in entry.paths" :key="i" :edges="p" />
          </article>
        </section>
      </details>
    </section>
    <section class="panel impact">
      <h2>下游影响路径</h2>
      <p v-if="previewError" class="notice error" role="alert">{{ previewError }} <button class="text-button" @click="updatePreview">重试</button></p>
      <p v-else-if="!preview" class="empty-note">{{ tracing ? '正在追踪实际投料…' : '勾选已核实的共同原料，查看受影响的下游批次。' }}</p>
      <template v-else-if="focus">
        <div class="focus-control"><label for="focus-lot">追踪至</label><select id="focus-lot" :value="focus.lot.id" @change="focusedId = Number($event.target.value)">
          <option v-for="entry in affected" :key="entry.lot.id" :value="entry.lot.id">{{ entry.lot.lotNo }} · {{ entry.lot.itemName }}</option>
        </select></div>
        <div class="focus-paths" data-testid="downstream-path">
          <TracePath v-for="(p,i) in focus.paths" :key="i" :edges="p" :root="focus.lot.lotNo" />
        </div>
        <details class="impact-details"><summary>影响清单与门店预览（{{ affected.length }} 批）</summary>
          <table class="line-table"><thead><tr><th>批号</th><th>品种</th><th>当前仓余</th></tr></thead><tbody><tr v-for="entry in affected" :key="entry.lot.id"><td>{{ entry.lot.lotNo }}</td><td>{{ entry.lot.itemName }} · {{ categoryLabels[entry.lot.category] }}</td><td>{{ entry.lot.onHand }} {{ entry.lot.unit }}</td></tr></tbody></table>
          <table v-if="preview.stores.length" class="line-table"><thead><tr><th>核查门店</th><th>成品批号</th><th>已发数量</th></tr></thead><tbody><tr v-for="s in preview.stores" :key="s.storeId + '/' + s.lotId"><td>{{ s.storeName }}</td><td>{{ s.lotNo }}</td><td>{{ s.quantity }} {{ s.unit }}</td></tr></tbody></table>
        </details>
      </template>
    </section>
  </div>
  <section v-if="mode === 'complaints' && (confirmed || rootIds.length)" class="panel recall-confirm">
    <div v-if="confirmed" class="notice success" role="status"><b>✓ 召回已确认</b> <a :href="recallHref(confirmed)" data-testid="open-recall">{{ confirmed }} · 查看冻结和门店任务</a></div>
    <form v-else novalidate @submit.prevent="confirmRecall">
      <label for="recall-reason">核实理由</label>
      <div class="reason-row"><input id="recall-reason" v-model="reason" :disabled="confirming" placeholder="填写选定这些原料批次的核查依据" /><button class="primary" data-testid="confirm-recall" :disabled="confirming || !preview">{{ confirming ? '确认中…' : '确认召回' }}</button></div>
      <p v-if="confirmError" class="notice error" role="alert">{{ confirmError }}</p>
    </form>
  </section>
</template>
