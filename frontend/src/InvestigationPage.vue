<script setup>
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { postJson, requestJson } from './api.js'
import { categoryLabels, documentHref, investigationHref, recallHref } from './navigation.js'
import TracePath from './TracePath.vue'

const props = defineProps({route: {type:Object,required:true}})
const editing = ref(true)
const narrowViewport = window.matchMedia('(max-width: 690px)')
const narrow = ref(narrowViewport.matches)
function resizeEvidence(event) { narrow.value = event.matches }
onMounted(() => narrowViewport.addEventListener('change', resizeEvidence))
onUnmounted(() => narrowViewport.removeEventListener('change', resizeEvidence))
let choicesLoaded = false, restoreVersion = 0, restoring = false, publishedHref = ''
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
  editing.value = false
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
async function restoreView(route) {
  const version = ++restoreVersion
  const savedId = route.number || cases.value[0]?.id
  if (route.href && route.href === publishedHref && comparison.value && !restoring) return
  restoring = true
  try {
    if (route.pair?.every(Boolean) && !route.number) {
      mode.value = 'lots'
      lotA.value = route.pair[0]
      lotB.value = route.pair[1]
      await readComparison()
    } else if (savedId) {
      await openSaved(savedId)
    } else {
      clearSearch()
      editing.value = true
    }
    if (version !== restoreVersion) return
    const direct = !route.number && route.pair?.every(Boolean)
    if (direct && (mode.value !== 'lots' || comparison.value?.lotA.lotNo !== route.pair[0] || comparison.value?.lotB.lotNo !== route.pair[1])) return
    if (!direct && savedId && String(record.value?.id) !== String(savedId)) return
    if (comparison.value) {
      const valid = new Set(comparison.value.common.map(entry => entry.lot.id))
      rootIds.value = (route.roots || []).filter(id => valid.has(id))
      focusedId.value = route.target || ''
      editing.value = false
    }
  } finally {
    if (version === restoreVersion) {
      restoring = false
      publishView()
    }
  }
}
onMounted(async () => {
  await loadChoices()
  choicesLoaded = true
  await restoreView(props.route)
})
watch(() => props.route.href, href => {
  if (choicesLoaded && href && href !== publishedHref) restoreView(props.route)
})

async function readComparison() {
  const attempt = searchVersion
  const params = new URLSearchParams({lotA:lotA.value.trim(),lotB:lotB.value.trim()})
  try {
    const data = await requestJson('/api/investigations/compare?' + params)
    if (attempt === searchVersion) {comparison.value = data; editing.value = false}
  } catch (e) { if (attempt === searchVersion) error.value = e.message }
}

async function investigate() {
  if (preparing.value || confirming.value) return
  if (editing.value && comparison.value) { editing.value = false; return }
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
      await readComparison()
    }
  } catch (e) { if (attempt === searchVersion) error.value = e.message }
  finally { if (attempt === searchVersion) preparing.value = false }
}

async function updatePreview() {
  const attempt = ++previewVersion
  preview.value = null; previewError.value = ''; confirmError.value = ''
  if (!comparison.value || !rootIds.value.length) { tracing.value = false; return }
  tracing.value = true
  try {
    const raw = record.value
      ? await postJson('/api/investigations/' + record.value.id + '/preview', {rootLotIds:rootIds.value})
      : await postJson('/api/investigations/compare/preview', {lotA:lotA.value.trim(),lotB:lotB.value.trim(),rootLotIds:rootIds.value})
    if (attempt === previewVersion) {
      preview.value = raw
      if (!raw.affected.some(entry => entry.lot.id === focusedId.value)) focusedId.value = ''
    }
  } catch (e) { if (attempt === previewVersion) previewError.value = e.message }
  finally { if (attempt === previewVersion) tracing.value = false }
}
watch(rootIds, updatePreview)
const affected = computed(() => [...(preview.value?.affected || [])].sort((a,b) => depth(b) - depth(a) || a.lot.lotNo.localeCompare(b.lot.lotNo)))
function depth(entry) { return entry.paths.reduce((max,p) => Math.max(max,p.length),0) }
const focus = computed(() => affected.value.find(entry => entry.lot.id === focusedId.value) || affected.value[0])
const viewHref = computed(() => investigationHref({
  id:record.value?.id, pair:[lotA.value.trim(),lotB.value.trim()],
  roots:rootIds.value, target:focusedId.value || focus.value?.lot.id
}))
function publishView() {
  if (!comparison.value || restoring || !/^#\/investigation(?:[/?]|$)/.test(location.hash)) return
  publishedHref = viewHref.value
  if (location.hash !== publishedHref) history.replaceState(history.state, '', publishedHref)
}
watch([viewHref,comparison], publishView)
async function confirmRecall() {
  if (!record.value || mode.value !== 'complaints' || !preview.value || !rootIds.value.length || confirming.value || confirmed.value) return
  if (!reason.value.trim()) { confirmError.value = '请填写核实理由后再确认召回。'; return }
  confirming.value = true; confirmError.value = ''
  try {
    const result = await postJson('/api/recalls', {investigationId:record.value.id,rootIds:rootIds.value,reason:reason.value.trim()})
    confirmed.value = result.recallNo
  } catch (e) { confirmError.value = e.message }
  finally { confirming.value = false }
}
</script>
<template>
  <div class="investigation-view">
    <section v-if="comparison && !editing" class="case-summary" data-testid="investigation-summary" aria-label="当前调查摘要">
      <div class="summary-top">
        <h2>{{ record ? '调查 ' + record.id : mode === 'lots' ? '批号比较' : '投诉调查' }}</h2>
        <button type="button" class="text-button" data-testid="edit-investigation" :disabled="confirming" @click="editing = true">{{ mode === 'complaints' ? '更换投诉' : '修改批号' }}</button>
      </div>
      <div class="summary-pair">
        <article v-for="(side,index) in [complaintA,complaintB]" :key="index" class="summary-complaint">
          <div class="summary-identity">
            <span v-if="mode === 'complaints' && side">{{ side.storeName }}</span>
            <strong>{{ (index === 0 ? comparison.lotA : comparison.lotB).itemName }}</strong>
            <b>{{ (index === 0 ? comparison.lotA : comparison.lotB).lotNo }}</b>
          </div>
          <div v-if="mode === 'complaints' && side" class="summary-evidence">
            <span>{{ side.complaintNo || ('投诉 ' + side.id) }}　{{ side.description }}</span>
            <a v-for="m in side.matches" :key="m.shipLineId" :href="documentHref('shipment',m.documentNo,m.lineNo,viewHref)">{{ m.documentNo }} / 第{{ m.lineNo }}行</a>
          </div>
        </article>
      </div>
    </section>

    <section v-else class="case-editor" aria-label="选择调查批次">
      <div class="editor-tools">
        <div class="case-modes" aria-label="调查方式">
          <button type="button" :aria-pressed="mode === 'complaints'" :disabled="confirming" @click="mode = 'complaints'">关联投诉</button>
          <button type="button" :aria-pressed="mode === 'lots'" :disabled="confirming" @click="mode = 'lots'">直接比较批号</button>
        </div>
        <select v-if="cases.length" aria-label="打开已保存调查" :disabled="confirming" @change="restoreView({number:$event.target.value}); $event.target.selectedIndex=0">
          <option value="">打开已保存调查</option><option v-for="c in cases" :value="c.id" :key="c.id">调查 {{ c.id }} · 投诉 {{ c.complaintAId }} / {{ c.complaintBId }}</option>
        </select>
      </div>
      <form novalidate @submit.prevent="investigate">
        <fieldset :disabled="confirming || preparing" class="editor-pair">
          <section v-for="side in ['a','b']" :key="side" class="editor-side">
            <div v-if="mode === 'complaints'">
              <label :for="'complaint-' + side">{{ side === 'a' ? '投诉甲' : '投诉乙' }}</label>
              <select :id="'complaint-' + side" :value="side === 'a' ? aId : bId" @change="side === 'a' ? aId = Number($event.target.value) : bId = Number($event.target.value)">
                <option value="">选择门店投诉</option>
                <option v-for="c in complaints" :key="c.id" :value="c.id">{{ c.storeName }} · {{ c.itemName }} · {{ c.lotNo }}（{{ c.complaintNo || c.id }}）</option>
              </select>
            </div>
            <div><label :for="'lot-' + side">{{ mode === 'complaints' ? '核对批号' : side === 'a' ? '成品批号甲' : '成品批号乙' }}</label>
              <input :id="'lot-' + side" :value="side === 'a' ? lotA : lotB" @input="side === 'a' ? lotA = $event.target.value : lotB = $event.target.value" placeholder="输入或扫描批号" autocomplete="off" />
            </div>
            <div v-if="mode === 'complaints' && (side === 'a' ? complaintA : complaintB)" class="editor-evidence">
              <span>{{ (side === 'a' ? complaintA : complaintB).description }}</span>
              <a v-for="m in (side === 'a' ? complaintA : complaintB).matches" :key="m.shipLineId" :href="documentHref('shipment',m.documentNo,m.lineNo,comparison ? viewHref : null)">{{ m.documentNo }} / 第{{ m.lineNo }}行</a>
            </div>
          </section>
        </fieldset>
        <div class="editor-submit"><button class="primary compact" data-testid="investigate" :disabled="preparing || confirming">{{ preparing ? '查询中…' : mode === 'complaints' ? '调查共同原料' : '比较批号' }}</button>
          <span v-if="mode === 'lots'" class="muted">直接比较可预览影响范围，确认召回需关联门店投诉。</span>
        </div>
      </form>
    </section>
    <p v-if="error" class="notice error" role="alert">{{ error }}</p>

    <div v-if="comparison && !editing" class="evidence-sheet">
      <section class="shared-lots">
        <h2>共同原料批次 <span class="lot-count">{{ comparison.common.length }}</span></h2>
        <p v-if="!comparison.common.length" class="empty-note">未找到共同原料批次。</p>
        <article v-for="c in comparison.common" :key="c.lot.id" class="common-entry" :data-root-id="c.lot.id">
          <div class="common-heading">
            <label class="root-choice"><input type="checkbox" :value="c.lot.id" v-model="rootIds" :disabled="confirming" :data-testid="'root-' + c.lot.lotNo" /><strong>{{ c.lot.lotNo }}</strong><span>{{ c.lot.itemName }}</span></label>
            <a v-if="c.lot.receiptNo" :href="documentHref('receipt',c.lot.receiptNo,null,viewHref)">入库单 {{ c.lot.receiptNo }}</a>
          </div>
          <details class="complaint-proofs" :open="!narrow">
            <summary>查看投诉投料行</summary>
            <div v-for="side in ['甲','乙']" class="upstream-proof" :key="side">
              <h3>{{ side }}侧投料</h3>
              <TracePath v-for="(p,i) in (side === '甲' ? c.pathsA : c.pathsB)" :key="i" :edges="p" :root="c.lot" :from="viewHref" compact />
            </div>
          </details>
        </article>
        <details class="more-evidence"><summary>两侧全部原料来源</summary>
          <section v-for="side in ['甲','乙']" :key="side"><h3>{{ side }}侧 · {{ side === '甲' ? lotA : lotB }}</h3>
            <article v-for="entry in (side === '甲' ? comparison.ancestorsA : comparison.ancestorsB)" :key="entry.lot.id">
              <a v-if="entry.lot.receiptNo" :href="documentHref('receipt',entry.lot.receiptNo,null,viewHref)">入库单 {{ entry.lot.receiptNo }}</a>
              <TracePath v-for="(p,i) in entry.paths" :key="i" :edges="p" :root="entry.lot" :from="viewHref" compact />
            </article>
          </section>
        </details>
      </section>

      <section class="downstream">
        <div class="downstream-heading"><h2>下游影响路径</h2>
          <div v-if="focus" class="target-choice"><label for="focus-lot">追踪至</label><select id="focus-lot" :value="focus.lot.id" @change="focusedId = Number($event.target.value)">
            <option v-for="entry in affected" :key="entry.lot.id" :value="entry.lot.id">{{ entry.lot.lotNo }} · {{ entry.lot.itemName }}</option>
          </select></div>
        </div>
        <p v-if="previewError" class="notice error" role="alert">{{ previewError }} <button class="text-button" @click="updatePreview">重试</button></p>
        <p v-else-if="!preview" class="empty-note">{{ tracing ? '正在追踪实际投料…' : rootIds.length || !comparison.common.length ? '当前没有可预览的下游路径。' : '勾选共同原料，查看各批次的实际投料路径。' }}</p>
        <template v-else-if="focus">
          <div class="selected-paths" data-testid="downstream-path" :data-target-id="focus.lot.id">
            <TracePath v-for="(p,i) in focus.paths" :key="i" :edges="p" :root="focus.lot" :from="viewHref" />
          </div>
          <details class="more-impact"><summary>影响清单与门店预览（{{ affected.length }} 批）</summary>
            <table class="line-table"><thead><tr><th>批号</th><th>品种</th><th>当前仓余</th></tr></thead><tbody><tr v-for="entry in affected" :key="entry.lot.id"><td>{{ entry.lot.lotNo }}</td><td>{{ entry.lot.itemName }} · {{ categoryLabels[entry.lot.category] }}</td><td>{{ entry.lot.onHand }} {{ entry.lot.unit }}</td></tr></tbody></table>
            <table v-if="preview.stores.length" class="line-table"><thead><tr><th>核查门店</th><th>成品批号</th><th>已发数量</th></tr></thead><tbody><tr v-for="s in preview.stores" :key="s.storeId + '/' + s.lotId"><td>{{ s.storeName }}</td><td>{{ s.lotNo }}</td><td>{{ s.quantity }} {{ s.unit }}</td></tr></tbody></table>
          </details>
        </template>
      </section>
    </div>
    <section v-if="!editing && mode === 'complaints' && (confirmed || rootIds.length)" class="confirm-area">
      <div v-if="confirmed" class="notice success" role="status"><b>✓ 召回已确认</b> <a :href="recallHref(confirmed)" data-testid="open-recall">{{ confirmed }} · 查看冻结和门店任务</a></div>
      <form v-else novalidate @submit.prevent="confirmRecall">
        <label for="recall-reason">核实理由</label>
        <div class="confirm-row"><input id="recall-reason" v-model="reason" :disabled="confirming" placeholder="填写选定这些原料批次的核查依据" /><button class="primary" data-testid="confirm-recall" :disabled="confirming || !preview">{{ confirming ? '确认中…' : '确认召回' }}</button></div>
        <p v-if="confirmError" class="notice error" role="alert">{{ confirmError }}</p>
      </form>
    </section>
  </div>
</template>
<style scoped>
.investigation-view { color: var(--ink); }
.investigation-view h2 { font-size: 20px; line-height: 1.35; letter-spacing: -.02em; }
.case-summary, .case-editor, .evidence-sheet, .confirm-area { background: #fff; border: 1px solid var(--line); }
.case-summary, .case-editor { padding: 16px 22px; border-radius: 5px; }
.summary-top, .common-heading, .downstream-heading, .editor-tools, .confirm-row { display: flex; align-items: center; justify-content: space-between; gap: 12px; }
.summary-top h2 { color: var(--muted); font-size: 15px; font-weight: 600; letter-spacing: 0; }
.summary-pair, .editor-pair { display: grid; grid-template-columns: repeat(2,minmax(0,1fr)); gap: 24px; }
.summary-pair { margin-top: 10px; }
.summary-complaint + .summary-complaint, .editor-side + .editor-side { border-left: 1px solid var(--line); padding-left: 23px; }
.summary-identity { display: flex; align-items: baseline; flex-wrap: wrap; gap: 3px 9px; font-size: 21px; line-height: 1.32; }
.summary-identity span { color: #39455a; font-size: 17px; }
.summary-identity b { font-variant-numeric: tabular-nums; overflow-wrap: anywhere; }
.summary-evidence, .editor-evidence { display: flex; flex-wrap: wrap; gap: 3px 11px; color: var(--muted); font-size: 14px; line-height: 1.5; overflow-wrap: anywhere; }
.summary-evidence { margin-top: 5px; }
.editor-tools { margin-bottom: 12px; flex-wrap: wrap; }
.case-modes { display: flex; border: 1px solid #acb9ce; border-radius: 4px; overflow: hidden; }
.case-modes button { padding: 7px 12px; border: 0; background: #fff; color: var(--muted); font-size: 14px; font-weight: 620; }
.case-modes button + button { border-left: 1px solid #c5cedd; }
.case-modes button[aria-pressed="true"] { background: #ecf1fc; color: var(--blue-dark); }
.editor-tools > select { max-width: 235px; width: auto; height: 36px; font-size: 14px; }
.editor-side { min-width: 0; display: grid; grid-template-columns: minmax(0,1.5fr) minmax(0,1fr); gap: 5px 10px; }
.editor-side:has(> :only-child) { display: block; }
.editor-side select, .editor-side input { height: 39px; }
.editor-side label { margin-bottom: 5px; }
.editor-evidence { grid-column: 1/-1; }
.editor-submit { display: flex; flex-wrap: wrap; align-items: center; gap: 8px 12px; margin-top: 12px; font-size: 14px; }
.investigation-view > .notice, .confirm-area .error { margin-top: 10px; }
.evidence-sheet { margin-top: 15px; display: grid; grid-template-columns: minmax(310px,.9fr) minmax(0,1.55fr); border-radius: 5px; }
.shared-lots, .downstream { min-width: 0; padding: 19px 22px; }
.shared-lots { border-right: 1px solid var(--line); }
.lot-count { display: inline-block; margin-left: 5px; font-size: 15px; color: var(--muted); font-weight: 550; }
.common-entry { border-top: 1px solid var(--line); padding: 10px 0; margin-top: 10px; }
.common-heading { flex-wrap: wrap; gap: 4px 10px; }
.common-heading a, .more-evidence a { font-size: 13px; }
.root-choice { display: flex; align-items: center; flex-wrap: wrap; gap: 5px 7px; margin: 0; font-size: 16px; cursor: pointer; }
.root-choice strong { overflow-wrap: anywhere; }
.root-choice input { width: 18px; height: 18px; flex: none; margin: 0; accent-color: var(--blue); }
.complaint-proofs > summary { display: none; }
.upstream-proof { margin-top: 10px; }
.upstream-proof h3 { color: var(--muted); font-size: 13px; font-weight: 550; margin-bottom: 3px; }
.upstream-proof :deep(.trace-path + .trace-path), .more-evidence :deep(.trace-path + .trace-path) { margin-top: 9px; }
.downstream-heading { flex-wrap: wrap; }
.target-choice { display: flex; align-items: center; gap: 8px; min-width: 0; max-width: 100%; }
.target-choice label { white-space: nowrap; margin: 0; color: var(--muted); font-size: 14px; }
.target-choice select { min-width: 0; width: 190px; max-width: 100%; height: 36px; font-size: 14px; }
.selected-paths { margin: 19px 0 18px; border-block: 1px solid #d8e1f2; background: #f6f8fd; padding: 21px 15px; }
.selected-paths :deep(.trace-path + .trace-path) { border-top: 1px solid #d4ddec; padding-top: 14px; margin-top: 14px; }
.more-evidence { border-top: 1px solid var(--line); padding-top: 11px; }
.more-impact { margin-top: 12px; }
.investigation-view summary { color: var(--blue); font-size: 14px; font-weight: 600; cursor: pointer; }
.more-evidence section, .more-evidence article { margin-top: 12px; }
.more-evidence h3 { font-size: 15px; }
.more-impact table { margin-top: 10px; width: 100%; }
.more-impact td { overflow-wrap: anywhere; }
.confirm-area { padding: 14px 22px; margin-top: 15px; border-radius: 5px; }
.confirm-area:has(.success) { padding: 0; border: 0; }
.confirm-row button { flex: none; }
@media (max-width: 850px) {
  .evidence-sheet { grid-template-columns: minmax(245px,.85fr) minmax(0,1.2fr); }
  .shared-lots, .downstream { padding: 15px; }
  .editor-side { grid-template-columns: minmax(0,1fr); }
}
@media (max-width: 690px) {
  .case-summary, .case-editor, .confirm-area { padding: 14px; }
  .summary-pair, .editor-pair, .evidence-sheet { grid-template-columns: minmax(0,1fr); gap: 0; }
  .summary-complaint + .summary-complaint, .editor-side + .editor-side {
    border-left: 0; padding-left: 0; border-top: 1px solid var(--line); padding-top: 11px; margin-top: 11px;
  }
  .complaint-proofs > summary { display: list-item; margin-top: 8px; }
  .shared-lots { border-right: 0; border-bottom: 1px solid var(--line); }
  .evidence-sheet { margin-top: 10px; }
  .summary-identity { font-size: 19px; }
  .summary-evidence { font-size: 13px; }
  .editor-side { gap: 8px; }
  .editor-tools > select { width: 100%; max-width: none; }
  .downstream-heading { display: grid; grid-template-columns: minmax(0,1fr); gap: 8px; }
  .target-choice { width: 100%; display: grid; grid-template-columns: minmax(0,1fr); gap: 4px; }
  .target-choice select { width: 100%; }
  .selected-paths { padding: 14px; margin-block: 12px; }
  .confirm-row { align-items: flex-start; flex-direction: column; }
}
</style>
