<template>
  <div class="login-screen">
    <div class="brand">
      <div class="logo">IFM</div>
      <h1>设备点检</h1>
      <p class="sub">扫码 · 逐项填值 · 现场拍照 · 异常即报</p>
    </div>

    <van-form class="login-form" @submit="onSubmit">
      <van-cell-group inset>
        <van-field
          v-model="form.username"
          name="username"
          label="账号"
          placeholder="工号 / 用户名"
          autocomplete="username"
          clearable
          :rules="[{ required: true, message: '请输入账号' }]"
        />
        <van-field
          v-model="form.password"
          type="password"
          name="password"
          label="密码"
          placeholder="登录密码"
          autocomplete="current-password"
          :rules="[{ required: true, message: '请输入密码' }]"
        />
      </van-cell-group>

      <div class="login-actions">
        <van-button round block type="primary" native-type="submit" :loading="loading" class="tap-44">
          登录
        </van-button>
        <p class="sub tip">
          账号由管理员在「系统管理 → 用户」里分配；现场只需点检执行权限。
        </p>
      </div>
    </van-form>

    <div class="login-foot sub">版本 {{ version }}</div>
  </div>
</template>

<script setup>
import { reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { showToast } from 'vant'
import { useAuthStore } from '@/stores/auth'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()

const loading = ref(false)
const form = reactive({ username: '', password: '' })
const version = (import.meta.env.VITE_APP_VERSION || 'dev').toString()

async function onSubmit() {
  loading.value = true
  try {
    const me = await auth.login({ username: form.username.trim(), password: form.password })
    // 点检员没有 execute 权限的话，登进来也干不了活，当场说清楚
    if (!auth.hasPerm('inspection', 'execute')) {
      showToast({ message: '该账号没有点检执行权限，请联系管理员', position: 'bottom' })
    } else {
      showToast({ message: `欢迎，${me.realName || me.username}`, position: 'bottom' })
    }
    const back = typeof route.query.redirect === 'string' ? route.query.redirect : '/tasks'
    router.replace(back)
  } catch (e) {
    // 提示已经在 http 拦截器里弹过，这里只需要结束 loading
  } finally {
    loading.value = false
  }
}
</script>

<style scoped>
.login-screen {
  min-height: 100vh;
  display: flex;
  flex-direction: column;
  padding: 0 0 calc(16px + env(safe-area-inset-bottom));
  background: linear-gradient(180deg, #e8f2ff 0%, var(--app-bg) 42%);
}

.brand {
  padding: 64px 24px 28px;
  text-align: center;
}

.logo {
  width: 64px;
  height: 64px;
  margin: 0 auto 14px;
  border-radius: 16px;
  background: var(--van-primary-color);
  color: #fff;
  font-weight: 700;
  font-size: 20px;
  letter-spacing: 1px;
  display: flex;
  align-items: center;
  justify-content: center;
  box-shadow: 0 8px 20px rgba(64, 158, 255, 0.32);
}

.brand h1 {
  margin: 0 0 6px;
  font-size: 20px;
  font-weight: 600;
}

.login-form {
  flex: 1;
}

.login-actions {
  padding: 20px 16px 0;
}

.login-actions :deep(.van-button) {
  height: 46px;
  font-size: 16px;
}

.tip {
  margin: 14px 4px 0;
  line-height: 1.6;
}

.login-foot {
  text-align: center;
  padding-bottom: 8px;
}
</style>
