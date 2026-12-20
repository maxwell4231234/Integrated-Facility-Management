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
        <svg class="login-art" viewBox="0 0 360 130" fill="none" xmlns="http://www.w3.org/2000/svg" aria-hidden="true">
          <defs>
            <mask id="login-orbit-mask">
              <rect width="360" height="130" fill="#fff"/>
              <circle cx="107" cy="33" r="15.6" fill="#000"/>
              <circle cx="253" cy="33" r="15.6" fill="#000"/>
              <circle cx="326" cy="64" r="15.6" fill="#000"/>
              <circle cx="253" cy="95" r="15.6" fill="#000"/>
              <circle cx="107" cy="95" r="15.6" fill="#000"/>
              <circle cx="34" cy="64" r="15.6" fill="#000"/>
            </mask>
            <mask id="login-gear-mask">
              <rect width="360" height="130" fill="#fff"/>
              <circle cx="180" cy="64" r="38" fill="#000"/>
            </mask>
          </defs>
          <g stroke="#eef5ff" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
            <ellipse cx="180" cy="64" rx="146" ry="36" stroke="#9cc4ff" stroke-width="1.3" stroke-dasharray="2 6" opacity="0.5" mask="url(#login-orbit-mask)"/>
            <g mask="url(#login-gear-mask)">
              <g transform="translate(180,64) rotate(-28)">
                <rect x="-47" y="-3" width="96" height="6" rx="3" stroke-width="1.8"/>
                <circle cx="-47" cy="0" r="6.5" stroke-width="1.8"/>
                <circle cx="-47" cy="0" r="2.6" stroke-width="1.5"/>
                <path d="M47 -3.8 L55 -6.2 L57 -3.8 L50 -1.1 L50 1.1 L57 3.8 L55 6.2 L47 3.8 Z" stroke-width="1.8"/>
              </g>
              <g transform="translate(180,64) rotate(26)">
                <rect x="-52" y="-4.8" width="25" height="9.6" rx="4.8" stroke-width="1.8"/>
                <path d="M-46 -2.6 V2.6 M-40 -2.6 V2.6" stroke-width="1.3" opacity="0.8"/>
                <rect x="-27" y="-2" width="61" height="4" rx="2" stroke-width="1.8"/>
                <path d="M34 -3 L46 0 L34 3 Z" stroke-width="1.8"/>
              </g>
            </g>
            <g transform="translate(180,64)">
              <g stroke-width="1.8">
                <rect x="-4" y="-38" width="8" height="11" rx="2" transform="rotate(0)"/>
                <rect x="-4" y="-38" width="8" height="11" rx="2" transform="rotate(30)"/>
                <rect x="-4" y="-38" width="8" height="11" rx="2" transform="rotate(60)"/>
                <rect x="-4" y="-38" width="8" height="11" rx="2" transform="rotate(90)"/>
                <rect x="-4" y="-38" width="8" height="11" rx="2" transform="rotate(120)"/>
                <rect x="-4" y="-38" width="8" height="11" rx="2" transform="rotate(150)"/>
                <rect x="-4" y="-38" width="8" height="11" rx="2" transform="rotate(180)"/>
                <rect x="-4" y="-38" width="8" height="11" rx="2" transform="rotate(210)"/>
                <rect x="-4" y="-38" width="8" height="11" rx="2" transform="rotate(240)"/>
                <rect x="-4" y="-38" width="8" height="11" rx="2" transform="rotate(270)"/>
                <rect x="-4" y="-38" width="8" height="11" rx="2" transform="rotate(300)"/>
                <rect x="-4" y="-38" width="8" height="11" rx="2" transform="rotate(330)"/>
              </g>
              <circle r="32" stroke-width="2.2"/>
              <circle r="25" stroke-width="1.2" opacity="0.5"/>
              <rect x="-18" y="-2" width="9" height="18" rx="1" stroke-width="1.5"/>
              <rect x="-5" y="-12" width="12" height="28" rx="1" stroke-width="1.5"/>
              <rect x="11" y="2" width="8" height="14" rx="1" stroke-width="1.5"/>
              <path d="M1 -12 V-19" stroke-width="1.4"/>
              <circle cx="1" cy="-20.5" r="1.5" fill="#eef5ff" stroke="none"/>
              <path d="M-15 3 H-12 M-15 8 H-12 M-15 13 H-12" stroke-width="1.1" opacity="0.8"/>
              <path d="M-2 -6 H1 M3 -6 H6 M-2 0 H1 M3 0 H6 M-2 6 H1 M3 6 H6 M-2 12 H1 M3 12 H6" stroke-width="1.1" opacity="0.85"/>
              <path d="M14 7 H17 M14 12 H17" stroke-width="1.1" opacity="0.8"/>
              <path d="M-20 16 H20" stroke-width="1.5"/>
            </g>
            <g transform="translate(107,33)">
              <circle r="15" stroke-width="2"/>
              <rect x="-7.5" y="-7" width="15" height="15" rx="2" stroke-width="1.7"/>
              <path d="M-3.5 -9.5 V-5 M3.5 -9.5 V-5 M-7.5 -3 H7.5" stroke-width="1.5"/>
              <path d="M-3.5 3.2 L-1 5.7 L4 0.7" stroke="#ffd166" stroke-width="1.9"/>
            </g>
            <g transform="translate(253,33)">
              <circle r="15" stroke-width="2"/>
              <path d="M-10 -2.5 L0 -8 L10 -2.5 L0 3 Z" stroke-width="1.7"/>
              <path d="M-5 0 V5.5 Q0 8.5 5 5.5 V0" stroke-width="1.7"/>
              <path d="M8 -2 V4" stroke-width="1.5"/>
              <circle cx="8" cy="5" r="1.4" fill="#ffd166" stroke="none"/>
            </g>
            <g transform="translate(326,64)">
              <circle r="15" stroke-width="2"/>
              <path d="M-7 -9 H2.5 L7 -4.5 V9 H-7 Z" stroke-width="1.7"/>
              <path d="M2.5 -9 V-4.5 H7" stroke-width="1.5"/>
              <path d="M-4 -1 H4 M-4 3 H4 M-4 6.5 H1.5" stroke-width="1.4"/>
            </g>
            <g transform="translate(253,95)">
              <circle r="15" stroke-width="2"/>
              <path d="M-9 -7 H-4" stroke-width="1.6"/>
              <path d="M-4 9 V-7 H10" stroke-width="1.7"/>
              <path d="M-4 3 L5 -7" stroke-width="1.4"/>
              <path d="M-9 9 H2" stroke-width="1.6"/>
              <path d="M6 -7 V-2" stroke-width="1.5"/>
              <path d="M6 -2 q3.5 0 3.5 3 q0 2 -2 2" stroke-width="1.5"/>
            </g>
            <g transform="translate(107,95)">
              <circle r="15" stroke-width="2"/>
              <rect x="-7.5" y="-7" width="15" height="14" rx="2" stroke-width="1.7"/>
              <path d="M-3.5 -9.5 V-5 M3.5 -9.5 V-5 M-7.5 -2.5 H7.5" stroke-width="1.5"/>
              <path d="M0 -2.5 V7 M-7.5 2.5 H7.5" stroke-width="1.3"/>
            </g>
            <g transform="translate(34,64)">
              <circle r="15" stroke-width="2"/>
              <path d="M-9 -4 Q-9 -6.5 -6.5 -6.5 H-1.5 L1.5 -4 H6.5 Q9 -4 9 -1.5 V6 Q9 8.5 6.5 8.5 H-6.5 Q-9 8.5 -9 6 Z" stroke-width="1.7"/>
              <path d="M-5 0 H5 M-5 3.5 H2" stroke-width="1.4"/>
            </g>
          </g>
        </svg>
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
  display: flex;
  flex-direction: column;
  padding: 44px 40px;
  color: #dbe6f5;
  background: linear-gradient(150deg, #1d4ed8, #0f2745 85%);
}

.login-art {
  display: block;
  width: 100%;
  height: auto;
  margin-top: auto;
  padding-top: 14px;
  flex-shrink: 0;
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
</style>
