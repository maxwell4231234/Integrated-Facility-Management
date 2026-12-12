<template>
  <van-tabbar v-model="active" fixed placeholder safe-area-inset-bottom>
    <van-tabbar-item name="tasks" icon="todo-list-o" @click="go('/tasks')">任务</van-tabbar-item>
    <van-tabbar-item name="scan" icon="scan" @click="go('/scan')">扫码</van-tabbar-item>
    <van-tabbar-item name="records" icon="records-o" @click="go('/records')">记录</van-tabbar-item>
    <van-tabbar-item name="profile" icon="user-o" @click="go('/profile')">我的</van-tabbar-item>
  </van-tabbar>
</template>

<script setup>
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'

const route = useRoute()
const router = useRouter()

// 扫码页是动线中的临时页，底部导航仍高亮「扫码」
const active = computed({
  get() {
    const p = route.path
    if (p.startsWith('/scan')) return 'scan'
    if (p.startsWith('/records')) return 'records'
    if (p.startsWith('/profile')) return 'profile'
    return 'tasks'
  },
  set() {
    /* 只读，点击由各 item 自己跳转 */
  }
})

function go(path) {
  if (route.path !== path) router.push(path)
}
</script>
