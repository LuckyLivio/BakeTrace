<script setup>
import { ref } from 'vue'
import { postJson } from './api.js'
const emit = defineEmits(['authenticated'])
const username = ref('')
const password = ref('')
const busy = ref(false)
const error = ref('')
async function submit() {
  if (busy.value) return
  error.value = ''
  if (!username.value.trim() || !password.value) { error.value = '请填写账号和密码。'; return }
  busy.value = true
  try { emit('authenticated', await postJson('/api/auth/login', {username: username.value.trim(), password: password.value})) }
  catch (e) { error.value = e.message }
  finally { busy.value = false }
}
</script>
<template>
  <main class="login-workspace">
    <section class="panel login-card">
      <h1>登录工作台</h1><p class="muted">使用你的业务账号进入食品批次追溯系统。</p>
      <form novalidate @submit.prevent="submit">
        <fieldset :disabled="busy">
          <label for="username">账号</label><input id="username" v-model="username" autocomplete="username" required />
          <label for="password">密码</label><input id="password" v-model="password" type="password" autocomplete="current-password" required />
        </fieldset>
        <p v-if="error" class="notice error" role="alert">{{ error }}</p>
        <button class="primary" type="submit" data-testid="login" :disabled="busy">{{ busy ? '登录中…' : '登录' }}</button>
      </form>
    </section>
  </main>
</template>
