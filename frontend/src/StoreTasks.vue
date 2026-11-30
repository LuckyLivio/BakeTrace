<script setup>
import { onActivated, ref, watch } from 'vue'
import { postJson, requestJson } from './api.js'
import { taskHref } from './navigation.js'
import { quantity } from './quantity.js'
const props = defineProps({number:String})
const entries = ref([]), task = ref(null), draft = ref([])
const busy = ref(false), posting = ref(false), error = ref(''), formError = ref('')
let sequence = 0, draftTask = null
function present(data) {
  task.value = data
  if (draftTask !== data.id || data.status === 'COMPLETED') {
    draftTask = data.id
    draft.value = data.lines.map(line => ({ ...line,
      received:line.received == null ? '' : quantity(line.received),
      remaining:line.remaining == null ? '' : quantity(line.remaining),
      sold:line.sold == null ? '' : quantity(line.sold), note:line.note || '' }))
  }
}
async function load() {
  const attempt = ++sequence
  busy.value = true; error.value = ''; formError.value = ''; task.value = null
  try {
    const data = await requestJson('/api/tasks' + (props.number ? '/' + encodeURIComponent(props.number) : ''))
    if (attempt === sequence) { if (props.number) present(data); else entries.value = data }
  } catch (e) { if (attempt === sequence) error.value = e.message }
  finally { if (attempt === sequence) busy.value = false }
}
onActivated(load)
watch(() => props.number, load)
async function submit() {
  if (!task.value || posting.value || task.value.status === 'COMPLETED') return
  formError.value = ''
  for (const row of draft.value) {
    if (![row.received,row.remaining,row.sold].every(n => /^\d+$/.test(n))) {
      formError.value = row.lotNo + ' 的实收、尚存、已售均需填写非负整数。'; return
    }
    if ((BigInt(row.received) !== BigInt(quantity(row.expected)) || BigInt(row.remaining) + BigInt(row.sold) !== BigInt(row.received)) && !row.note.trim()) {
      formError.value = row.lotNo + ' 的数量存在差异，请填写差异说明。'; return
    }
  }
  const id = task.value.id
  posting.value = true
  try {
    const data = await postJson('/api/tasks/' + id + '/receipt', {lines:draft.value.map(({lotId,received,remaining,sold,note}) => ({lotId,received,remaining,sold,note:note.trim()}))})
    if (String(id) === props.number) present(data)
  } catch (e) { if (String(id) === props.number) formError.value = e.message }
  finally { posting.value = false }
}
</script>
<template>
  <p v-if="busy" class="loading" role="status">正在读取本店核查任务…</p>
  <div v-else-if="error" class="notice error" role="alert">{{ error }} <button class="text-button" @click="load">重试</button></div>
  <section v-else-if="!number" class="panel">
    <div class="panel-heading"><h2>本店核查任务</h2><button class="secondary compact" @click="load">刷新</button></div>
    <p v-if="!entries.length" class="empty-note">本店暂无召回核查任务。</p>
    <table v-else class="line-table"><thead><tr><th>关联召回单</th><th>应核查</th><th>状态</th><th>任务</th></tr></thead><tbody>
      <tr v-for="t in entries" :key="t.id"><td>{{ t.recallNo }}</td><td>{{ quantity(t.totalExpected) }} 件</td><td>{{ t.status === 'COMPLETED' ? '已回执' : '待核查' }}</td><td><a :href="taskHref(t.id)">打开任务 {{ t.id }}</a></td></tr>
    </tbody></table>
  </section>
  <section v-else-if="task" class="panel">
    <div class="panel-heading"><h2>{{ task.storeName }} · 任务 {{ task.id }}</h2><strong>应核查 {{ quantity(task.totalExpected) }} 件</strong></div>
    <p class="task-context">关联召回单 {{ task.recallNo }}。按成品批次填写实际核查件数，数量有差异时请说明原因。</p>
    <p v-if="task.status === 'COMPLETED'" class="notice success" role="status">✓ 本店已回执 · {{ task.completedBy }} {{ task.completedAt?.replace('T',' ') }}</p>
    <form novalidate @submit.prevent="submit"><fieldset :disabled="posting || task.status === 'COMPLETED'">
      <div class="table-viewport"><table class="line-table task-table"><thead><tr><th>批号 / 品种</th><th>应核查</th><th>实收</th><th>尚存</th><th>已售</th><th>差异说明</th></tr></thead><tbody>
        <tr v-for="row in draft" :key="row.lotId"><td><strong>{{ row.lotNo }}</strong><small>{{ row.itemName }}</small></td><td>{{ quantity(row.expected) }} 件</td>
          <td v-for="(label,key) in {received:'实收',remaining:'尚存',sold:'已售'}" :key="key"><input v-model="row[key]" inputmode="numeric" :data-testid="key + '-' + row.lotNo" :aria-label="row.lotNo + label" placeholder="件数" /></td>
          <td><input v-model="row.note" :data-testid="'note-' + row.lotNo" :aria-label="row.lotNo + '差异说明'" placeholder="有差异时必填" /></td>
        </tr>
      </tbody></table></div>
    </fieldset>
    <p v-if="formError" class="notice error" role="alert">{{ formError }}</p>
    <div v-if="task.status !== 'COMPLETED'" class="form-actions"><button type="submit" class="primary" data-testid="submit-task" :disabled="posting">{{ posting ? '提交中…' : '提交核查回执' }}</button></div>
    </form>
  </section>
</template>
