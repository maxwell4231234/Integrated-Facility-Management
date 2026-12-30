<template>
  <div class="login-page">
    <div class="login-wrap">
      <!-- 左侧封面 -->
      <section class="hero">
        <div class="brand">
          <div class="brand-mark">IFM</div>
          <h1>综合设施管理</h1>
        </div>
        <p class="brand-en">Integrated Facility Management</p>
        <p class="slogan"><span class="slogan-line"></span>精细化设施管理，数字化工程运维</p>
        <svg class="scene" viewBox="0 0 660 356" fill="none" xmlns="http://www.w3.org/2000/svg" aria-hidden="true">
      <defs>
        <filter id="glow" x="-80%" y="-80%" width="260%" height="260%">
          <feGaussianBlur stdDeviation="5" result="b"/>
          <feMerge><feMergeNode in="b"/><feMergeNode in="SourceGraphic"/></feMerge>
        </filter>
        <filter id="soft" x="-90%" y="-90%" width="280%" height="280%">
          <feGaussianBlur stdDeviation="14"/>
        </filter>

        <radialGradient id="padGlow" cx="50%" cy="50%" r="50%">
          <stop offset="0" stop-color="#93c5fd" stop-opacity=".55"/>
          <stop offset=".55" stop-color="#60a5fa" stop-opacity=".20"/>
          <stop offset="1" stop-color="#60a5fa" stop-opacity="0"/>
        </radialGradient>
        <radialGradient id="hubGlow" cx="50%" cy="50%" r="50%">
          <stop offset="0" stop-color="#93c5fd" stop-opacity=".65"/>
          <stop offset=".5" stop-color="#60a5fa" stop-opacity=".25"/>
          <stop offset="1" stop-color="#60a5fa" stop-opacity="0"/>
        </radialGradient>

        <linearGradient id="topHub" x1="0" y1="0" x2="1" y2="1">
          <stop offset="0" stop-color="#ffffff" stop-opacity=".98"/>
          <stop offset=".55" stop-color="#e4efff" stop-opacity=".98"/>
          <stop offset="1" stop-color="#c7dcfc" stop-opacity=".98"/>
        </linearGradient>
        <linearGradient id="topSat" x1="0" y1="0" x2="1" y2="1">
          <stop offset="0" stop-color="#ffffff" stop-opacity=".98"/>
          <stop offset="1" stop-color="#dbe9fd" stop-opacity=".98"/>
        </linearGradient>
        <linearGradient id="sideL" x1="0" y1="0" x2="0" y2="1">
          <stop offset="0" stop-color="#bcd6fb" stop-opacity=".98"/>
          <stop offset="1" stop-color="#8db4ee" stop-opacity=".98"/>
        </linearGradient>
        <linearGradient id="sideR" x1="0" y1="0" x2="0" y2="1">
          <stop offset="0" stop-color="#9ec3f4" stop-opacity=".98"/>
          <stop offset="1" stop-color="#6f9fe4" stop-opacity=".98"/>
        </linearGradient>
        <linearGradient id="beam" x1="0" y1="1" x2="0" y2="0">
          <stop offset="0" stop-color="#5cb4ff" stop-opacity=".26"/>
          <stop offset="1" stop-color="#5cb4ff" stop-opacity="0"/>
        </linearGradient>
        <linearGradient id="lineFade" x1="0" y1="0" x2="1" y2="0">
          <stop offset="0" stop-color="#5fb0ff" stop-opacity=".75"/>
          <stop offset="1" stop-color="#5fb0ff" stop-opacity=".28"/>
        </linearGradient>

        <!-- 24x24 线性图标 -->
        <g id="ic-tool">
          <path d="M14.7 6.3a4.2 4.2 0 0 0-5.6 5.6L4 17l3 3 5.1-5.1a4.2 4.2 0 0 0 5.6-5.6l-2.6 2.6-2.5-2.5 2.6-2.6z"
                stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"/>
        </g>
        <g id="ic-cap">
          <path d="M2.5 9.5 12 4.5l9.5 5L12 14.5 2.5 9.5z" stroke="currentColor" stroke-width="1.8" stroke-linejoin="round"/>
          <path d="M6.5 11.8v4.2c0 1.4 2.5 2.5 5.5 2.5s5.5-1.1 5.5-2.5v-4.2M21.5 9.5v5" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"/>
        </g>
        <g id="ic-file">
          <path d="M6 3h8l4 4v14H6z" stroke="currentColor" stroke-width="1.8" stroke-linejoin="round"/>
          <path d="M14 3v4h4M9 12h6M9 15.5h6M9 19h3.5" stroke="currentColor" stroke-width="1.6" stroke-linecap="round"/>
        </g>
        <g id="ic-hardhat">
          <path d="M4 15.5a8 8 0 0 1 16 0" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"/>
          <path d="M2.5 15.5h19v2.4h-19z" stroke="currentColor" stroke-width="1.8" stroke-linejoin="round"/>
          <path d="M9 8.3V5.2h6v3.1" stroke="currentColor" stroke-width="1.8" stroke-linejoin="round"/>
        </g>
        <g id="ic-cal">
          <rect x="3.5" y="5" width="17" height="15.5" rx="2.2" stroke="currentColor" stroke-width="1.8"/>
          <path d="M3.5 10h17M8 3v4M16 3v4" stroke="currentColor" stroke-width="1.7" stroke-linecap="round"/>
          <path d="M8 14h2M12 14h2M16 14h.4M8 17.4h2M12 17.4h2" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"/>
        </g>
        <g id="ic-folder">
          <path d="M3 7a2 2 0 0 1 2-2h4.4l2 2.2H19a2 2 0 0 1 2 2V18a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z"
                stroke="currentColor" stroke-width="1.8" stroke-linejoin="round"/>
          <path d="M3 9.6h18" stroke="currentColor" stroke-width="1.3" opacity=".55"/>
        </g>
        <!-- 中心齿轮 -->
        <g id="ic-hub">
          <g stroke="currentColor" stroke-width="2" stroke-linejoin="round">
            <rect x="-2.3" y="-22" width="4.6" height="8.2" rx="1.8" transform="rotate(0)"/>
            <rect x="-2.3" y="-22" width="4.6" height="8.2" rx="1.8" transform="rotate(30)"/>
            <rect x="-2.3" y="-22" width="4.6" height="8.2" rx="1.8" transform="rotate(60)"/>
            <rect x="-2.3" y="-22" width="4.6" height="8.2" rx="1.8" transform="rotate(90)"/>
            <rect x="-2.3" y="-22" width="4.6" height="8.2" rx="1.8" transform="rotate(120)"/>
            <rect x="-2.3" y="-22" width="4.6" height="8.2" rx="1.8" transform="rotate(150)"/>
            <rect x="-2.3" y="-22" width="4.6" height="8.2" rx="1.8" transform="rotate(180)"/>
            <rect x="-2.3" y="-22" width="4.6" height="8.2" rx="1.8" transform="rotate(210)"/>
            <rect x="-2.3" y="-22" width="4.6" height="8.2" rx="1.8" transform="rotate(240)"/>
            <rect x="-2.3" y="-22" width="4.6" height="8.2" rx="1.8" transform="rotate(270)"/>
            <rect x="-2.3" y="-22" width="4.6" height="8.2" rx="1.8" transform="rotate(300)"/>
            <rect x="-2.3" y="-22" width="4.6" height="8.2" rx="1.8" transform="rotate(330)"/>
          </g>
          <circle r="14.5" stroke="currentColor" stroke-width="2"/>
          <circle r="7" stroke="currentColor" stroke-width="1.7"/>
          <circle r="2.3" fill="currentColor" stroke="none"/>
        </g>
        <g id="ic-user">
          <circle cx="12" cy="8" r="3.6" stroke="currentColor" stroke-width="1.7"/>
          <path d="M4.8 20.2c.6-3.5 3.6-5.4 7.2-5.4s6.6 1.9 7.2 5.4" stroke="currentColor" stroke-width="1.7" stroke-linecap="round"/>
        </g>
        <g id="ic-lock">
          <rect x="4.6" y="10.5" width="14.8" height="9.8" rx="2" stroke="currentColor" stroke-width="1.7"/>
          <path d="M8 10.5V7.6a4 4 0 0 1 8 0v2.9M12 14.4v2.2" stroke="currentColor" stroke-width="1.7" stroke-linecap="round"/>
        </g>
      </defs>

      <!-- 背景光斑 -->
      <ellipse cx="330" cy="212" rx="250" ry="140" fill="url(#hubGlow)" opacity=".35" filter="url(#soft)"/>
      <ellipse cx="120" cy="120" rx="140" ry="100" fill="url(#padGlow)" opacity=".25" filter="url(#soft)"/>


      <!-- 轨道环 -->
      <ellipse cx="330" cy="222" rx="286" ry="112" stroke="#3b82f6" stroke-opacity=".18" stroke-width="1" stroke-dasharray="2 9"/>
      <ellipse cx="328" cy="220" rx="212" ry="82" stroke="#3b82f6" stroke-opacity=".20" stroke-width="1" stroke-dasharray="1 7"/>

      <!-- 连接线路（在平台下层） -->
      <g stroke-linecap="round">
        <path d="M330 215 Q 250 202 190 128" stroke="#3b82f6" stroke-opacity=".45" stroke-width="1.4"/>
        <path d="M330 215 Q 410 200 470 124" stroke="#3b82f6" stroke-opacity=".45" stroke-width="1.4"/>
        <path d="M330 215 Q 210 226 108 225" stroke="#3b82f6" stroke-opacity=".45" stroke-width="1.4"/>
        <path d="M330 215 Q 450 222 552 223" stroke="#3b82f6" stroke-opacity=".45" stroke-width="1.4"/>
        <path d="M330 215 Q 280 292 218 312" stroke="#3b82f6" stroke-opacity=".45" stroke-width="1.4"/>
        <path d="M330 215 Q 380 294 444 314" stroke="#3b82f6" stroke-opacity=".45" stroke-width="1.4"/>

        <g class="dash" stroke="#1d4ed8" stroke-opacity=".85" stroke-width="1.6" stroke-dasharray="3 13">
          <path d="M330 215 Q 250 202 190 128"/>
          <path d="M330 215 Q 410 200 470 124"/>
          <path d="M330 215 Q 210 226 108 225"/>
          <path d="M330 215 Q 450 222 552 223"/>
          <path d="M330 215 Q 280 292 218 312"/>
          <path d="M330 215 Q 380 294 444 314"/>
        </g>
      </g>

      <!-- 线路上的节点 -->
      <g fill="#f59e0b" filter="url(#glow)">
        <circle cx="256" cy="196" r="2.6" opacity=".9"/>
        <circle cx="404" cy="196" r="2.6" opacity=".9"/>
        <circle cx="210" cy="224" r="2.6" opacity=".9"/>
        <circle cx="452" cy="222" r="2.6" opacity=".9"/>
        <circle cx="277" cy="278" r="2.6" opacity=".9"/>
        <circle cx="385" cy="278" r="2.6" opacity=".9"/>
      </g>

      <!-- 中心平台 -->
      <g transform="translate(330,215)">
        <ellipse cx="0" cy="10" rx="134" ry="64" fill="url(#hubGlow)" class="pulse"/>
        <polygon points="0,-38 78,0 0,38 -78,0" fill="url(#topHub)"/>
        <polygon points="-78,0 0,38 0,53 -78,15" fill="url(#sideL)"/>
        <polygon points="78,0 0,38 0,53 78,15" fill="url(#sideR)"/>
        <polygon points="0,-38 78,0 0,38 -78,0" stroke="#2563eb" stroke-opacity=".8" stroke-width="1.4"/>
        <polygon points="0,-28 57,0 0,28 -57,0" fill="rgba(59,130,246,.08)" stroke="rgba(37,99,235,.4)" stroke-width="1"/>
        <g transform="translate(0,-3) scale(1.16)" color="#1d4ed8">
          <use href="#ic-hub"/>
        </g>
      </g>

      <!-- 卫星节点：维保 -->
      <g transform="translate(190,128)">
        <ellipse cx="0" cy="8" rx="86" ry="36" fill="url(#padGlow)"/>
        <polygon points="0,-22 44,0 0,22 -44,0" fill="url(#topSat)"/>
        <polygon points="-44,0 0,22 0,32 -44,10" fill="url(#sideL)"/>
        <polygon points="44,0 0,22 0,32 44,10" fill="url(#sideR)"/>
        <polygon points="0,-22 44,0 0,22 -44,0" stroke="#3b82f6" stroke-opacity=".7" stroke-width="1.2"/>
        <polygon points="0,-15 30,0 0,15 -30,0" fill="rgba(59,130,246,.06)" stroke="rgba(37,99,235,.3)" stroke-width=".8"/>
        <g transform="translate(0,-1) scale(1.24)" color="#1d4ed8">
          <use href="#ic-tool" transform="translate(-12,-12)"/>
        </g>
      </g>

      <!-- 卫星节点：培训 -->
      <g transform="translate(470,124)">
        <ellipse cx="0" cy="8" rx="86" ry="36" fill="url(#padGlow)"/>
        <polygon points="0,-22 44,0 0,22 -44,0" fill="url(#topSat)"/>
        <polygon points="-44,0 0,22 0,32 -44,10" fill="url(#sideL)"/>
        <polygon points="44,0 0,22 0,32 44,10" fill="url(#sideR)"/>
        <polygon points="0,-22 44,0 0,22 -44,0" stroke="#3b82f6" stroke-opacity=".7" stroke-width="1.2"/>
        <polygon points="0,-15 30,0 0,15 -30,0" fill="rgba(59,130,246,.06)" stroke="rgba(37,99,235,.3)" stroke-width=".8"/>
        <g transform="translate(0,-1) scale(1.24)" color="#1d4ed8">
          <use href="#ic-cap" transform="translate(-12,-12)"/>
        </g>
      </g>

      <!-- 卫星节点：排班 -->
      <g transform="translate(108,225)">
        <ellipse cx="0" cy="8" rx="80" ry="32" fill="url(#padGlow)"/>
        <polygon points="0,-20 40,0 0,20 -40,0" fill="url(#topSat)"/>
        <polygon points="-40,0 0,20 0,29 -40,9" fill="url(#sideL)"/>
        <polygon points="40,0 0,20 0,29 40,9" fill="url(#sideR)"/>
        <polygon points="0,-20 40,0 0,20 -40,0" stroke="#3b82f6" stroke-opacity=".7" stroke-width="1.2"/>
        <polygon points="0,-13.5 27,0 0,13.5 -27,0" fill="rgba(59,130,246,.06)" stroke="rgba(37,99,235,.3)" stroke-width=".8"/>
        <g transform="translate(0,-1) scale(1.16)" color="#1d4ed8">
          <use href="#ic-cal" transform="translate(-12,-12)"/>
        </g>
      </g>

      <!-- 卫星节点：工程 -->
      <g transform="translate(552,223)">
        <ellipse cx="0" cy="8" rx="80" ry="32" fill="url(#padGlow)"/>
        <polygon points="0,-20 40,0 0,20 -40,0" fill="url(#topSat)"/>
        <polygon points="-40,0 0,20 0,29 -40,9" fill="url(#sideL)"/>
        <polygon points="40,0 0,20 0,29 40,9" fill="url(#sideR)"/>
        <polygon points="0,-20 40,0 0,20 -40,0" stroke="#3b82f6" stroke-opacity=".7" stroke-width="1.2"/>
        <polygon points="0,-13.5 27,0 0,13.5 -27,0" fill="rgba(59,130,246,.06)" stroke="rgba(37,99,235,.3)" stroke-width=".8"/>
        <g transform="translate(0,-1) scale(1.16)" color="#1d4ed8">
          <use href="#ic-hardhat" transform="translate(-12,-12)"/>
        </g>
      </g>

      <!-- 卫星节点：合同 -->
      <g transform="translate(218,312)">
        <ellipse cx="0" cy="8" rx="80" ry="32" fill="url(#padGlow)"/>
        <polygon points="0,-20 40,0 0,20 -40,0" fill="url(#topSat)"/>
        <polygon points="-40,0 0,20 0,29 -40,9" fill="url(#sideL)"/>
        <polygon points="40,0 0,20 0,29 40,9" fill="url(#sideR)"/>
        <polygon points="0,-20 40,0 0,20 -40,0" stroke="#3b82f6" stroke-opacity=".7" stroke-width="1.2"/>
        <polygon points="0,-13.5 27,0 0,13.5 -27,0" fill="rgba(59,130,246,.06)" stroke="rgba(37,99,235,.3)" stroke-width=".8"/>
        <g transform="translate(0,-1) scale(1.16)" color="#1d4ed8">
          <use href="#ic-file" transform="translate(-12,-12)"/>
        </g>
      </g>

      <!-- 卫星节点：文件 -->
      <g transform="translate(444,314)">
        <ellipse cx="0" cy="8" rx="80" ry="32" fill="url(#padGlow)"/>
        <polygon points="0,-20 40,0 0,20 -40,0" fill="url(#topSat)"/>
        <polygon points="-40,0 0,20 0,29 -40,9" fill="url(#sideL)"/>
        <polygon points="40,0 0,20 0,29 40,9" fill="url(#sideR)"/>
        <polygon points="0,-20 40,0 0,20 -40,0" stroke="#3b82f6" stroke-opacity=".7" stroke-width="1.2"/>
        <polygon points="0,-13.5 27,0 0,13.5 -27,0" fill="rgba(59,130,246,.06)" stroke="rgba(37,99,235,.3)" stroke-width=".8"/>
        <g transform="translate(0,-1) scale(1.16)" color="#1d4ed8">
          <use href="#ic-folder" transform="translate(-12,-12)"/>
        </g>
      </g>

      <!-- 氛围粒子 -->
      <g fill="#60a5fa">
        <circle cx="62" cy="74" r="1.6" opacity=".7"/>
        <circle cx="118" cy="42" r="1.1" opacity=".5"/>
        <circle cx="256" cy="66" r="1.5" opacity=".6"/>
        <circle cx="330" cy="40" r="1.2" opacity=".55"/>
        <circle cx="418" cy="58" r="1.6" opacity=".65"/>
        <circle cx="612" cy="86" r="1.4" opacity=".6"/>
        <circle cx="636" cy="164" r="1.8" opacity=".5"/>
        <circle cx="46" cy="176" r="1.4" opacity=".55"/>
        <circle cx="70" cy="318" r="1.6" opacity=".6"/>
        <circle cx="322" cy="342" r="1.2" opacity=".5"/>
        <circle cx="560" cy="330" r="1.5" opacity=".55"/>
        <circle cx="600" cy="286" r="1.1" opacity=".45"/>
        <circle cx="352" cy="96" r="1.1" opacity=".45"/>
        <circle cx="152" cy="330" r="1.2" opacity=".5"/>
      </g>
      <!-- 技术十字 -->
      <g stroke="#60a5fa" stroke-opacity=".5" stroke-width="1">
        <path d="M84 112h8M88 108v8"/>
        <path d="M580 68h8M584 64v8"/>
        <path d="M612 262h8M616 258v8"/>
        <path d="M42 248h8M46 244v8"/>
      </g>
    </svg>
      </section>

      <!-- 右侧登录卡 -->
      <section class="login-card">
        <svg class="card-deco" viewBox="0 0 210 120" fill="none" xmlns="http://www.w3.org/2000/svg" aria-hidden="true">
      <g stroke="#3b82f6" stroke-width="1" stroke-opacity=".45">
        <path d="M60 120 L60 86 L92 54 L150 54"/>
        <path d="M92 86 L128 86 L156 58"/>
        <path d="M150 54 L150 30 L182 30 L198 14"/>
        <path d="M128 86 L128 104 L160 104"/>
      </g>
      <g fill="#60a5fa">
        <circle cx="60" cy="86" r="2.2"/>
        <circle cx="92" cy="54" r="2.2"/>
        <circle cx="150" cy="54" r="2.2"/>
        <circle cx="128" cy="86" r="2.2"/>
        <circle cx="182" cy="30" r="2"/>
        <circle cx="198" cy="14" r="1.6"/>
      </g>
    </svg>
        <h2>登录</h2>
        <p class="tip">请使用管理员分配的账号登录</p>
        <el-form :model="form" :rules="rules" ref="formRef" label-position="top" class="login-form" @submit.prevent>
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
        <div class="card-foot">IFM · 综合设施管理平台</div>
      </section>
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
  position: relative;
  height: 100%;
  overflow: auto;
  display: flex;
  align-items: center;
  justify-content: center;
  color: #16233c;
  background:
    radial-gradient(900px 620px at 20% 24%, rgba(191, 219, 254, 0.55), transparent 65%),
    radial-gradient(760px 560px at 88% 82%, rgba(219, 234, 254, 0.55), transparent 62%),
    linear-gradient(160deg, #f7faff 0%, #eef4fc 48%, #e9f1fb 100%);
}

/* 蓝图网格底纹 */
.login-page::before {
  content: "";
  position: fixed;
  inset: 0;
  background-image:
    repeating-linear-gradient(30deg, rgba(37, 99, 235, 0.075) 0 1px, transparent 1px 46px),
    repeating-linear-gradient(-30deg, rgba(37, 99, 235, 0.055) 0 1px, transparent 1px 46px);
  -webkit-mask-image: radial-gradient(ellipse at 42% 48%, #000 0%, rgba(0, 0, 0, 0.55) 45%, transparent 78%);
  mask-image: radial-gradient(ellipse at 42% 48%, #000 0%, rgba(0, 0, 0, 0.55) 45%, transparent 78%);
  pointer-events: none;
}
.login-page::after {
  content: "";
  position: fixed;
  left: 0;
  right: 0;
  top: 0;
  height: 1px;
  background: linear-gradient(90deg, transparent, rgba(37, 99, 235, 0.35), transparent);
  pointer-events: none;
}

.login-wrap {
  position: relative;
  z-index: 1;
  width: 100%;
  min-height: 100%;
  max-width: 1300px;
  margin: 0 auto;
  padding: 28px 36px;
  display: flex;
  align-items: center;
  gap: 40px;
}

/* ---------------- 左侧封面 ---------------- */
.hero {
  flex: 1;
  min-width: 0;
  padding: 10px 0;
}

.brand { display: flex; align-items: center; gap: 14px; }
.brand-mark {
  width: 46px;
  height: 46px;
  flex: none;
  border-radius: 12px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 15px;
  font-weight: 800;
  letter-spacing: 1px;
  color: #eaf4ff;
  background: linear-gradient(150deg, #3b82f6, #1d4ed8);
  border: 1px solid rgba(29, 78, 216, 0.5);
  box-shadow: 0 10px 22px rgba(37, 99, 235, 0.28), inset 0 1px 0 rgba(255, 255, 255, 0.32);
}
.brand h1 {
  margin: 0;
  font-size: 38px;
  line-height: 1.2;
  letter-spacing: 4px;
  font-weight: 700;
  color: #0f2347;
}
.brand-en {
  margin: 8px 0 0 60px;
  font-size: 12.5px;
  letter-spacing: 2.4px;
  color: #5c7ba6;
  text-transform: uppercase;
  font-weight: 500;
}
.slogan {
  display: flex;
  align-items: center;
  gap: 12px;
  margin: 20px 0 2px;
  font-size: 17px;
  letter-spacing: 2.5px;
  color: #1d4ed8;
  font-weight: 500;
}
.slogan-line {
  width: 26px;
  height: 3px;
  border-radius: 2px;
  flex: none;
  background: linear-gradient(90deg, #2563eb, rgba(37, 99, 235, 0));
}
.scene {
  display: block;
  width: 100%;
  max-width: 800px;
  height: auto;
  margin: 2px 0 -10px -10px;
}
.dash { animation: dashmove 7s linear infinite; }
@keyframes dashmove { to { stroke-dashoffset: -120; } }
.pulse { animation: pulse 3.6s ease-in-out infinite; }
@keyframes pulse { 0%, 100% { opacity: 0.55; } 50% { opacity: 1; } }

/* ---------------- 右侧登录卡 ---------------- */
.login-card {
  position: relative;
  flex: none;
  width: 392px;
  padding: 36px 34px 32px;
  border-radius: 16px;
  background: #ffffff;
  border: 1px solid #dfe8f6;
  box-shadow: 0 26px 60px rgba(30, 64, 128, 0.14), 0 2px 6px rgba(30, 64, 128, 0.05);
  overflow: hidden;
}
.login-card::before {
  content: "";
  position: absolute;
  right: -70px;
  bottom: -90px;
  width: 240px;
  height: 240px;
  background: radial-gradient(circle, rgba(59, 130, 246, 0.10), transparent 68%);
  pointer-events: none;
}
.card-deco {
  position: absolute;
  right: 0;
  bottom: 0;
  width: 190px;
  height: 104px;
  opacity: 0.3;
  pointer-events: none;
}
.login-card h2 {
  margin: 0 0 8px;
  font-size: 24px;
  font-weight: 700;
  letter-spacing: 1px;
  color: #10203c;
}
.tip {
  margin: 0 0 26px;
  font-size: 13px;
  color: #6d81a0;
}

.login-form { position: relative; z-index: 1; }
.login-form :deep(.el-form-item) { margin-bottom: 20px; }
.login-form :deep(.el-form-item__label) {
  margin-bottom: 8px;
  padding: 0;
  height: auto;
  line-height: 1.4;
  font-size: 13.5px;
  color: #263752;
}
.login-form :deep(.el-form-item.is-required:not(.is-no-asterisk) > .el-form-item__label::before) {
  color: #ef7b6b;
  margin-right: 4px;
}
.login-form :deep(.el-input) { --el-input-height: 44px; }
.login-form :deep(.el-input__wrapper) {
  height: 44px;
  padding: 0 13px;
  border-radius: 8px;
  background: #f5f8fd;
  box-shadow: 0 0 0 1px #d7e2f2 inset;
  transition: box-shadow 0.15s, background 0.15s;
}
.login-form :deep(.el-input__wrapper:hover) {
  box-shadow: 0 0 0 1px #b9cde9 inset;
}
.login-form :deep(.el-input__wrapper.is-focus) {
  background: #ffffff;
  box-shadow: 0 0 0 1px #3b82f6 inset, 0 0 0 3px rgba(59, 130, 246, 0.14);
}
.login-form :deep(.el-input__inner) {
  color: #1c2c47;
  font-size: 14px;
}
.login-form :deep(.el-input__inner::placeholder) { color: #94a6c0; }
.login-form :deep(.el-input__prefix) { color: #7c93b5; }
.login-form :deep(.el-input__prefix .el-icon) { font-size: 16px; }

.submit {
  width: 100%;
  height: 44px;
  margin-top: 6px;
  border: 0;
  border-radius: 8px;
  font-size: 15px;
  font-weight: 600;
  letter-spacing: 6px;
  background: linear-gradient(90deg, #2563eb 0%, #1d4ed8 100%) !important;
  box-shadow: 0 10px 22px rgba(37, 99, 235, 0.28), inset 0 1px 0 rgba(255, 255, 255, 0.25);
}
.submit:hover,
.submit:focus {
  background: linear-gradient(90deg, #1d4ed8 0%, #1e40af 100%) !important;
}

.card-foot {
  position: relative;
  z-index: 1;
  margin-top: 26px;
  padding-top: 16px;
  border-top: 1px solid #eaf0f8;
  font-size: 11.5px;
  letter-spacing: 1.2px;
  color: #8a9bb6;
}

/* 窄屏：上下堆叠 */
@media (max-width: 1080px) {
  .login-wrap {
    flex-direction: column;
    gap: 26px;
    padding: 28px 24px;
  }
  .hero { padding: 0; width: 100%; max-width: 620px; }
  .brand h1 { font-size: 30px; letter-spacing: 3px; }
  .scene { max-width: 560px; margin: 2px auto -6px; }
  .login-card { width: 100%; max-width: 420px; }
}
</style>
