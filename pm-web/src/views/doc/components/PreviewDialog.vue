<template>
  <el-dialog v-model="visible" :title="title" width="1000px" top="4vh" destroy-on-close @closed="clear">
    <div class="pv-toolbar">
      <span class="pv-file" :title="curVersion?.fileName">{{ curVersion?.fileName || '' }}</span>
      <span class="pv-sp" />
      <el-button size="small" :icon="Download" :disabled="!curVersion" @click="onDownload">下载</el-button>
      <el-button size="small" :disabled="!src" @click="onOpenNew">新窗口打开</el-button>
    </div>
    <div class="pv-body" v-loading="loading" element-loading-text="正在生成预览，Office 文件首次打开约需数秒…">
      <div v-if="kind === 'pdf'" class="preview-wrap">
        <iframe :src="src" class="preview-frame" />
      </div>
      <div v-else-if="kind === 'img'" class="preview-img">
        <img :src="src" alt="预览" />
      </div>
      <div v-else-if="!loading" class="preview-empty">
        <p>{{ hint }}</p>
        <el-button v-if="curVersion" size="small" :icon="Download" @click="onDownload">下载文件</el-button>
      </div>
    </div>
  </el-dialog>
</template>

<script setup>
import { ref } from 'vue'
import { Download } from '@element-plus/icons-vue'
import * as api from '@/api/doc'

const IMG_EXT = ['png', 'jpg', 'jpeg', 'gif', 'webp', 'bmp']
const OFFICE_EXT = ['doc', 'docx', 'xls', 'xlsx', 'ppt', 'pptx', 'wps', 'et', 'dps']

const visible = ref(false)
const loading = ref(false)
const title = ref('')
const kind = ref('')
const src = ref('')
const hint = ref('')
const curFile = ref(null)
const curVersion = ref(null)

function clear() {
  if (src.value) {
    URL.revokeObjectURL(src.value)
  }
  src.value = ''
  kind.value = ''
  hint.value = ''
  loading.value = false
  curFile.value = null
  curVersion.value = null
}

/** 打开某个版本的预览：图片 / PDF 直出，Office 走服务端转 PDF（失败降级提示下载） */
async function open(row, v) {
  if (!row || !v) return
  clear()
  curFile.value = row
  curVersion.value = v
  title.value = `${row.fileNo || ''} · ${v.versionLabel || ''} · ${v.fileName || ''}`
  visible.value = true

  const ext = (v.fileName || '').split('.').pop().toLowerCase()
  const isImg = IMG_EXT.includes(ext)
  const isPdf = ext === 'pdf'
  const isOffice = OFFICE_EXT.includes(ext)
  if (!isImg && !isPdf && !isOffice) {
    hint.value = '该格式暂不支持在线预览，请下载后查看。'
    return
  }
  loading.value = true
  try {
    const url = await api.previewBlob(row.id, v.id)
    if (!url) {
      hint.value = isOffice
        ? '服务端未能转换为 PDF（可能未安装 LibreOffice、转换超时或文件过大），请下载后查看。'
        : '预览失败，请下载后查看。'
      return
    }
    src.value = url
    kind.value = isImg && !isPdf ? 'img' : 'pdf'
  } catch (e) {
    const status = e?.response?.status
    if (status === 415) {
      hint.value = '该格式暂不支持在线预览，请下载后查看。'
    } else if (status === 404) {
      hint.value = '文件已不存在，可能被清理，请到版本里重新上传。'
    } else {
      hint.value = '预览失败，请下载后查看。'
    }
  } finally {
    loading.value = false
  }
}

async function onDownload() {
  if (!curFile.value || !curVersion.value) return
  try {
    await api.downloadVersion(curFile.value.id, curVersion.value.id, curVersion.value.fileName)
  } catch (e) { /* 拦截器已提示 */ }
}

function onOpenNew() {
  if (src.value) window.open(src.value, '_blank')
}

defineExpose({ open })
</script>

<style scoped>
.pv-toolbar { display: flex; align-items: center; gap: 8px; margin-bottom: 8px; }
.pv-file { font-size: 12px; color: #606266; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.pv-sp { flex: 1; }
.pv-body { min-height: 62vh; }
.preview-wrap { width: 100%; }
.preview-frame { width: 100%; height: 68vh; border: 0; }
.preview-img { text-align: center; }
.preview-img img { max-width: 100%; max-height: 68vh; }
.preview-empty { padding: 60px 0; text-align: center; color: #909399; }
.preview-empty p { margin: 0 0 12px; font-size: 13px; }
</style>
