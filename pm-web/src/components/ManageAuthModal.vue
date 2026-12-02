<template>
  <el-dialog
    :model-value="store.visible"
    title="管理密码验证"
    width="420px"
    :close-on-click-modal="false"
    append-to-body
    @close="onClose"
  >
    <div class="tip">
      该操作属于管理动作，请输入<b>全局管理密码</b>。验证通过后 30 分钟内免重复输入。
    </div>
    <el-input
      v-model="password"
      type="password"
      show-password
      size="large"
      placeholder="请输入管理密码"
      autofocus
      @keyup.enter="onSubmit"
    />
    <div v-if="store.error" class="error">{{ store.error }}</div>
    <template #footer>
      <el-button @click="onClose">取消</el-button>
      <el-button type="primary" :loading="store.loading" @click="onSubmit">验证</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
import { ref, watch } from 'vue'
import { useManageAuthStore } from '@/store/manageAuth'

const store = useManageAuthStore()
const password = ref('')

watch(
  () => store.visible,
  (v) => {
    if (v) password.value = ''
  }
)

async function onSubmit() {
  if (!password.value) return
  const ok = await store.submit(password.value)
  if (ok) password.value = ''
}

function onClose() {
  store.close(false)
}
</script>

<style scoped>
.tip {
  color: #5f6b7d;
  font-size: 13px;
  line-height: 1.7;
  margin-bottom: 14px;
}

.error {
  color: #f56c6c;
  font-size: 13px;
  margin-top: 8px;
}
</style>
