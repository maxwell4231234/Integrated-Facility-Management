<template>
  <div class="page">
    <el-result icon="info" :title="title" sub-title="该模块尚未开发，将在后续阶段交付。当前可先使用「维保管理」完整链路验证框架能力。">
      <template #extra>
        <el-button type="primary" @click="$router.push('/maintenance/dashboard')">前往维保管理</el-button>
        <el-button @click="$router.push('/')">返回门户</el-button>
      </template>
    </el-result>
  </div>
</template>

<script setup>
import { computed } from 'vue'
import { useRoute } from 'vue-router'

const route = useRoute()
const names = {
  training: '培训管理',
  contract: '合同管理',
  project: '工程施工',
  schedule: '排班管理',
  doc: '作业指导文件'
}
const title = computed(() => names[route.params.module] || '模块建设中')
</script>
