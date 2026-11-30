<script setup>
import { ref, watch } from 'vue'
import { requestJson } from './api.js'

const props = defineProps({
  row: { type: Object, required: true },
  index: { type: Number, required: true },
  type: { type: String, required: true },
  revision: { type: Number, required: true }
})
const emit = defineEmits(['remove', 'update-lot', 'update-quantity'])
const batch = ref(null)
const hint = ref('')
watch(() => [props.row.lotNo.trim(), props.revision], ([lot], _, onCleanup) => {
  batch.value = null
  hint.value = ''
  if (!lot) return
  let active = true
  const timer = window.setTimeout(async () => {
    try {
      const rows = await requestJson('/api/lots?lotNo=' + encodeURIComponent(lot))
      if (active) {
        batch.value = rows[0] ?? null
        if (!batch.value) hint.value = '未找到该批号，请核对原始单据。'
      }
    } catch (error) {
      if (active) hint.value = error.message
    }
  }, 250)
  onCleanup(() => { active = false; window.clearTimeout(timer) })
}, { immediate: true })
</script>

<template>
  <tr class="edit-row">
    <td class="line-no">{{ index }}</td>
    <td>
      <span class="mobile-caption">批号</span>
      <input :value="row.lotNo" :aria-label="'第' + index + '行批号'" :data-testid="'line-lot-' + index"
             :placeholder="type === 'production' ? '输入投料批号' : '输入成品批号'" autocomplete="off" spellcheck="false"
             @input="emit('update-lot', $event.target.value)" />
      <small v-if="batch" class="lot-meta">{{ batch.itemName }} · 在仓 {{ batch.onHand }} {{ batch.unit }}<b v-if="batch.status === 'HELD'"> · 已冻结</b></small>
      <small v-else-if="hint" class="lot-meta lookup-error">{{ hint }}</small>
    </td>
    <td>
      <span class="mobile-caption">{{ type === 'production' ? '实际耗用量' : '实发数量' }}</span>
      <div class="quantity-field">
        <input :value="row.quantity" inputmode="decimal" :aria-label="'第' + index + '行数量'" :data-testid="'line-qty-' + index"
               placeholder="填写数量" @input="emit('update-quantity', $event.target.value)" />
        <span>{{ batch?.unit }}</span>
      </div>
    </td>
    <td class="row-actions"><button type="button" class="delete" :data-testid="'remove-line-' + index" :aria-label="'删除第' + index + '行'" @click="emit('remove')">删除</button></td>
  </tr>
</template>
