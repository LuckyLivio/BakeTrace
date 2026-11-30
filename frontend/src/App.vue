<script setup>
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import TransactionPage from './TransactionPage.vue'
import DocumentDetail from './DocumentDetail.vue'
import LoginPage from './LoginPage.vue'
import InvestigationPage from './InvestigationPage.vue'
import RecallPage from './RecallPage.vue'
import StoreComplaints from './StoreComplaints.vue'
import StoreTasks from './StoreTasks.vue'
import { labels, operations, readRoute, workspaces } from './navigation.js'
import { requestJson, postJson } from './api.js'

const route = ref(readRoute())
const user = ref(null)
const loading = ref(true)
const sessionError = ref('')
const loggingOut = ref(false)
const nav = computed(() => workspaces[user.value?.role] || [])
const home = computed(() => nav.value[0])
const current = computed(() => route.value?.type === 'home' ? {type: home.value} : route.value)
const allowed = computed(() => current.value?.documentNo
  ? ['WAREHOUSE','QUALITY'].includes(user.value?.role)
  : nav.value.includes(current.value?.type))
const title = computed(() => !user.value ? '登录工作台' : !allowed.value ? '无法打开此页' :
  current.value.documentNo ? operations[current.value.type].name + '详情' :
  current.value.number && current.value.type === 'recalls' ? '召回单详情' :
  current.value.number && current.value.type === 'tasks' ? '核查回执' : labels[current.value.type])
const navKey = computed(() => current.value?.documentNo && user.value?.role === 'QUALITY' ? 'investigation' : current.value?.type)
watch(title, value => { document.title = value + ' · BakeTrace' }, { immediate: true })
function navigate() { route.value = readRoute(); window.scrollTo(0, 0) }
function expire() { user.value = null; sessionError.value = '' }
function goHome() {
  if (home.value) location.replace('#/' + home.value)
}
function authenticated(identity) {
  user.value = identity
  if (!route.value || route.value.type === 'home' || !allowed.value) goHome()
}
async function restore() {
  loading.value = true
  sessionError.value = ''
  try { authenticated(await requestJson('/api/auth/me')) }
  catch (e) { if (e.status !== 401) sessionError.value = e.message }
  finally { loading.value = false }
}
async function logout() {
  loggingOut.value = true
  try { await postJson('/api/auth/logout', {}); expire(); location.replace('#/') }
  catch (e) { sessionError.value = e.message }
  finally { loggingOut.value = false }
}
onMounted(() => { window.addEventListener('hashchange', navigate); window.addEventListener('session-expired', expire); restore() })
onUnmounted(() => { window.removeEventListener('hashchange', navigate); window.removeEventListener('session-expired', expire) })
</script>
<template>
  <header class="masthead">
    <div class="shell masthead-inner">
      <a class="brand" :href="'#/' + (home || '')" aria-label="BakeTrace 首页">
        <span class="brand-mark" aria-hidden="true"><i></i><i></i><i></i><i></i></span><span lang="en">BakeTrace</span>
      </a>
      <span class="system-name">食品批次追溯系统</span>
      <nav v-if="user" aria-label="业务导航">
        <a v-for="key in nav" :key="key" :href="'#/' + key" :aria-current="navKey === key ? 'page' : undefined">{{ labels[key] }}</a>
      </nav>
      <div v-if="user" class="identity"><span>{{ user.displayName }}</span><button class="text-button" data-testid="logout" :disabled="loggingOut" @click="logout">退出</button></div>
    </div>
  </header>
  <p v-if="sessionError" class="shell notice error" role="alert">{{ sessionError }} <button v-if="!user" class="text-button" @click="restore">重试</button></p>
  <p v-if="loading" class="shell loading">正在检查登录状态…</p>
  <LoginPage v-else-if="!user" @authenticated="authenticated" />
  <main v-else class="shell" :class="{ 'case-main': current?.type === 'investigation' && !current.documentNo, 'recall-main': current?.type === 'recalls' && current.number }">
    <template v-if="allowed">
      <div class="page-heading">
        <a v-if="current.documentNo || (current.number && current.type !== 'investigation')" class="back-link" data-testid="return-to-workspace" :href="(current.documentNo && user.role === 'QUALITY' && current.from) || ('#/' + navKey)">← {{ labels[navKey] }}</a>
        <h1>{{ title }}</h1>
        <p v-if="current.documentNo || (operations[current.type] && !current.number)">{{ current.documentNo || operations[current.type].help }}</p>
      </div>
      <KeepAlive :key="user.username" :max="12">
        <DocumentDetail v-if="current.documentNo" :type="current.type" :number="current.documentNo" :line="current.line" />
        <TransactionPage v-else-if="operations[current.type]" :key="current.type" :type="current.type" />
        <InvestigationPage v-else-if="current.type === 'investigation'" :route="current" />
        <RecallPage v-else-if="current.type === 'recalls'" :number="current.number" :role="user.role" />
        <StoreComplaints v-else-if="current.type === 'complaints'" />
        <StoreTasks v-else :number="current.number" />
      </KeepAlive>
    </template>
    <section v-else class="panel invalid-route"><h1>无法打开此页</h1><p>请检查链接或使用当前账号的工作入口。</p><a :href="'#/' + home">返回工作台</a></section>
  </main>
</template>
