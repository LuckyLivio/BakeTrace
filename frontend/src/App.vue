<script setup>
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import TransactionPage from './TransactionPage.vue'
import DocumentDetail from './DocumentDetail.vue'
import { operations, readRoute } from './navigation.js'

const route = ref(readRoute())
const operation = computed(() => operations[route.value?.type])
const title = computed(() => route.value?.documentNo ? operation.value.name + '详情' : operation.value?.title || '页面未找到')
watch(title, value => { document.title = value + ' · BakeTrace' }, { immediate: true })

function navigate() {
  route.value = readRoute()
  window.scrollTo(0, 0)
}
onMounted(() => window.addEventListener('hashchange', navigate))
onUnmounted(() => window.removeEventListener('hashchange', navigate))
</script>

<template>
  <header class="masthead">
    <div class="shell masthead-inner">
      <a class="brand" href="#/receipt" aria-label="BakeTrace 原料入库">
        <span class="brand-mark" aria-hidden="true"><i></i><i></i><i></i><i></i></span>
        <span lang="en">BakeTrace</span>
      </a>
      <span class="system-name">食品批次追溯系统</span>
      <nav aria-label="仓库业务导航">
        <a v-for="(op, key) in operations" :key="key" :href="'#/' + key"
           :aria-current="route?.type === key ? 'page' : undefined">{{ op.title }}</a>
      </nav>
    </div>
  </header>
  <main class="shell">
    <div v-if="route" class="page-heading">
      <a v-if="route.documentNo" class="back-link" :href="'#/' + route.type">← {{ operation.title }}</a>
      <h1>{{ title }}</h1>
      <p>{{ route.documentNo ? route.documentNo : operation.help }}</p>
    </div>
    <KeepAlive>
      <TransactionPage v-if="route && !route.documentNo" :key="route.type" :type="route.type" />
      <DocumentDetail v-else-if="route" :type="route.type" :number="route.documentNo" />
    </KeepAlive>
    <section v-if="!route" class="panel invalid-route">
      <h1>页面未找到</h1><a href="#/receipt">返回原料入库</a>
    </section>
  </main>
</template>
