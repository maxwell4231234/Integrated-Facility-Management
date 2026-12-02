<template>
  <div class="login-page">
    <div class="login-box">
      <div class="login-left">
        <div class="logo">IFM</div>
        <h1>综合设施管理</h1>
        <p class="en">Integrated Facility Management</p>
        <p>维保计划 · 培训 · 合同 · 工程 · 排班 · 作业文件</p>
        <ul>
          <li>周期 + 起始月 + 基准日，一次排定全年 12 个月</li>
          <li>年度计划、月度计划、现场登记同源，一条作业一条记录</li>
          <li>全局管理密码保护关键操作，全量审计留痕</li>
        </ul>
      </div>
      <div class="login-right">
        <h2>登录</h2>
        <p class="tip">请使用管理员分配的账号登录</p>
        <el-form :model="form" :rules="rules" ref="formRef" label-position="top" @submit.prevent>
          <el-form-item label="用户名" prop="username">
            <el-input v-model="form.username" size="large" placeholder="请输入用户名" :prefix-icon="User" />
          </el-form-item>
          <el-form-item label="密码" prop="password">
            <el-input
              v-model="form.password"
              type="password"
              size="large"
              show-password
              placeholder="请输入密码"
              :prefix-icon="Lock"
              @keyup.enter="onSubmit"
            />
          </el-form-item>
          <el-button type="primary" size="large" class="submit" :loading="loading" @click="onSubmit">
            登 录
          </el-button>
        </el-form>
        <p class="hint">默认账号 admin / Admin@123（首次上线请立即修改）</p>
      </div>
    </div>
  </div>
</template>

<script setup>
import { ref } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import { User, Lock } from '@element-plus/icons-vue'
import { useUserStore } from '@/store/user'
import { useDictStore } from '@/store/dict'

const router = useRouter()
const route = useRoute()
const userStore = useUserStore()
const dictStore = useDictStore()

const formRef = ref()
const loading = ref(false)
const form = ref({ username: 'admin', password: '' })
const rules = {
  username: [{ required: true, message: '请输入用户名', trigger: 'blur' }],
  password: [{ required: true, message: '请输入密码', trigger: 'blur' }]
}

async function onSubmit() {
  await formRef.value.validate()
  loading.value = true
  try {
    await userStore.login(form.value)
    await dictStore.load(true)
    ElMessage.success('登录成功')
    router.push(route.query.redirect || '/')
  } catch (e) {
    /* 错误提示已由拦截器统一处理 */
  } finally {
    loading.value = false
  }
}
</script>

<style scoped>
.login-page {
  height: 100%;
  display: flex;
  align-items: center;
  justify-content: center;
  background: radial-gradient(circle at 20% 20%, #24313f, #10161d 70%);
}

.login-box {
  display: flex;
  width: 860px;
  min-height: 460px;
  border-radius: 14px;
  overflow: hidden;
  box-shadow: 0 20px 60px rgba(0, 0, 0, 0.45);
}

.login-left {
  flex: 1;
  padding: 44px 40px;
  color: #dbe6f5;
  background: linear-gradient(150deg, #1d4ed8, #0f2745 85%);
}

.logo {
  width: 46px;
  height: 46px;
  border-radius: 10px;
  background: rgba(255, 255, 255, 0.16);
  display: flex;
  align-items: center;
  justify-content: center;
  font-weight: 700;
  font-size: 15px;
  letter-spacing: 0.5px;
}

.login-left h1 {
  font-size: 24px;
  margin: 18px 0 2px;
  line-height: 1.35;
  letter-spacing: 1px;
}

.login-left p {
  color: #a9c0dd;
  font-size: 13px;
  margin: 0 0 24px;
}

/* 英文全称紧贴中文名，字号小一号、字距放开，和下面的功能列表拉开层次 */
.login-left p.en {
  color: #cfe0f3;
  font-size: 12px;
  letter-spacing: 0.6px;
  margin: 0 0 14px;
  font-weight: 500;
}

.login-left ul {
  padding-left: 18px;
  color: #c3d5ec;
  font-size: 13px;
  line-height: 2.1;
}

.login-right {
  width: 400px;
  background: #fff;
  padding: 44px 38px;
}

.login-right h2 {
  margin: 0 0 6px;
  font-size: 22px;
}

.tip {
  color: #8a95a5;
  font-size: 13px;
  margin: 0 0 22px;
}

.submit {
  width: 100%;
  margin-top: 6px;
}

.hint {
  margin-top: 18px;
  color: #a0aab8;
  font-size: 12px;
}
</style>
