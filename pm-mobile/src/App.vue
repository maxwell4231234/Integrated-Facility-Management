<template>
  <router-view v-slot="{ Component }">
    <keep-alive :include="['TaskList', 'Records']">
      <component :is="Component" />
    </keep-alive>
  </router-view>
</template>

<script setup>
// 移动端只有一个外壳：页面切换靠 router，底部导航在 TaskList / Records / Profile 里各自渲染
</script>
