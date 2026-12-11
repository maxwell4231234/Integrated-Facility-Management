<template>
  <div class="qr-label">
    <div v-if="loading" class="ph">生成中…</div>
    <template v-else-if="code">
      <img :src="url" :width="size" :height="size" alt="点检二维码" />
      <div class="meta">
        <div class="name">{{ name }}</div>
        <div class="no">{{ eqpNo || '—' }}</div>
        <div class="ver">版本 v{{ qrVer }}</div>
      </div>
    </template>
    <div v-else class="ph err">{{ error || '暂无二维码' }}</div>
  </div>
</template>

<script setup>
/**
 * 点检二维码标签。
 *
 * 出码用本地 `qrcode` 库（不调外网生成接口）：内网部署环境往往不能出公网，
 * 而且设备编号本身不该出现在第三方服务的日志里。
 *
 * 内容来自后端 /inspection/qr/asset/{id}，已是签名后的 `IFM1|A|{id}|{hmac16}`；
 * 前端只负责画出来，绝不在本地拼签名 —— 密钥不能下发到浏览器。
 */
import { ref, watch } from 'vue'
import QRCode from 'qrcode'
import { insQrCode } from '@/api/inspection'

const props = defineProps({
  assetId: { type: [Number, String], required: true },
  /** 直接给内容时跳过接口（批量打印已经在列表里拿到 code 了，不用再取一次） */
  value: { type: String, default: '' },
  size: { type: Number, default: 140 }
})

const loading = ref(false)
const code = ref('')
const url = ref('')
const name = ref('')
const eqpNo = ref('')
const qrVer = ref(1)
const error = ref('')

async function render(text) {
  if (!text) {
    url.value = ''
    return
  }
  // margin 1：标签纸本来就窄，留白太宽会把码压小
  url.value = await QRCode.toDataURL(text, { margin: 1, width: props.size * 2, errorCorrectionLevel: 'M' })
}

async function load() {
  error.value = ''
  if (props.value) {
    code.value = props.value
    name.value = ''
    eqpNo.value = ''
    qrVer.value = 0
    await render(props.value)
    return
  }
  loading.value = true
  try {
    const data = await insQrCode(props.assetId)
    code.value = data.code
    name.value = data.name
    eqpNo.value = data.eqpNo
    qrVer.value = data.qrVer
    await render(data.code)
  } catch (e) {
    code.value = ''
    error.value = e?.message || '取码失败'
  } finally {
    loading.value = false
  }
}

watch(() => [props.assetId, props.value], load, { immediate: true })

defineExpose({ code, refresh: load })
</script>

<style scoped>
.qr-label { display: inline-flex; flex-direction: column; align-items: center; gap: 4px; }
.qr-label img { display: block; }
.meta { text-align: center; line-height: 1.3; }
.name { font-size: 12px; }
.no { font-size: 12px; color: #606266; font-family: monospace; }
.ver { font-size: 11px; color: #909399; }
.ph { width: 140px; height: 140px; display: flex; align-items: center; justify-content: center;
      color: #909399; font-size: 12px; border: 1px dashed #dcdfe6; border-radius: 4px; }
.ph.err { color: #f56c6c; border-color: #fbc4c4; }
</style>
