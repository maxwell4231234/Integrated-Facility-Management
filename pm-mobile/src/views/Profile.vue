<template>
  <div class="screen">
    <van-nav-bar title="我的" fixed placeholder />

    <div class="screen-body">
      <div class="person">
        <div class="avatar">{{ initial }}</div>
        <div class="who">
          <div class="name">{{ auth.realName || auth.profile?.username || '未登录' }}</div>
          <div class="sub">{{ auth.profile?.username }} · {{ roleText }}</div>
        </div>
      </div>

      <van-cell-group inset class="mt12">
        <van-cell title="点检执行权限">
          <template #value>
            <van-tag :type="canExecute ? 'success' : 'danger'" plain>{{ canExecute ? '有' : '无' }}</van-tag>
          </template>
        </van-cell>
        <van-cell title="服务器" :label="apiBase" />
        <van-cell title="客户端版本" :value="version" />
      </van-cell-group>

      <van-cell-group inset class="mt12">
        <van-cell title="刷新账号信息" is-link @click="refresh" />
        <van-cell title="关于" is-link @click="about" />
      </van-cell-group>

      <div class="pad">
        <van-button block round plain type="danger" class="tap-44" @click="doLogout">退出登录</van-button>
      </div>

      <p class="sub foot">
        现场问题：先看「任务」→「扫码」是否正常；照片拍不上多为相机权限被拒，可在系统设置里重新授权。
      </p>
    </div>

    <TabBar />
  </div>
</template>

<script setup>
import { computed, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { showConfirmDialog, showDialog, showToast } from 'vant'
import TabBar from '@/components/TabBar.vue'
import { useAuthStore } from '@/stores/auth'

defineOptions({ name: 'Profile' })

const router = useRouter()
const auth = useAuthStore()

const version = (import.meta.env.VITE_APP_VERSION || 'dev').toString()
// 壳里是绝对地址，H5 里是相对 /api，这里都显示成人能看懂的样子
const apiBase = computed(() => {
  const base = import.meta.env.VITE_API_BASE
  if (base) return base
  return `${location.origin}/api`
})

const canExecute = computed(() => auth.hasPerm('inspection', 'execute'))
const initial = computed(() => (auth.realName || auth.profile?.username || '?').slice(0, 1).toUpperCase())
const roleText = computed(() => {
  const roles = auth.profile?.roles
  if (Array.isArray(roles) && roles.length) return roles.map((r) => r.name || r.code || r).join('、')
  return auth.profile?.superAdmin ? '超级管理员' : '普通用户'
})

async function refresh() {
  try {
    await auth.loadMe()
    showToast({ message: '已刷新', position: 'bottom' })
  } catch (e) {
    /* 提示已由 http 层弹出 */
  }
}

function about() {
  showDialog({
    title: '设备点检',
    message: `版本 ${version}\n接口 ${apiBase.value}\n\n扫码 → 逐项填值 → 现场拍照 → 异常即报。\n断网时填写内容会留在本机，恢复后重新提交即可。`
  })
}

async function doLogout() {
  try {
    await showConfirmDialog({ title: '退出登录', message: '退出后需要重新输入账号密码' })
  } catch {
    return
  }
  await auth.logout()
  router.replace('/login')
}

onMounted(() => {
  // 进页面顺手拉一次，保证权限/角色是最新的（改过权限不用重登）
  auth.loadMe().catch(() => {})
})
</script>

<style scoped>
.mt12 { margin-top: 12px; }
.pad { padding: 20px 16px 0; }

.person {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 18px 16px;
  background: #fff;
}

.avatar {
  width: 52px;
  height: 52px;
  border-radius: 14px;
  background: var(--van-primary-color);
  color: #fff;
  font-size: 20px;
  font-weight: 700;
  display: flex;
  align-items: center;
  justify-content: center;
}

.who {
  min-width: 0;
}

.name {
  font-size: 17px;
  font-weight: 600;
}

.foot {
  margin: 18px 16px 0;
  line-height: 1.7;
}
</style>
