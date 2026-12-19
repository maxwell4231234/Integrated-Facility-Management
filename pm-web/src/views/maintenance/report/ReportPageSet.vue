<template>
  <div ref="root" class="wb-rpt">
    <!-- ==================== 封面 ==================== -->
    <div class="page">
      <div class="page-header">
        <img v-if="logo" :src="logo" alt="logo" />
        <div v-else class="brand-fallback">综合设施管理 IFM</div>
      </div>
      <div class="page-body">
        <div class="cover-title">
          <span class="title-blank">
            <input v-if="!readonly" v-model="model.titlePrefix" />
            <span v-else class="static">{{ model.titlePrefix || '　' }}</span>
          </span>维保检查记录表<span v-if="!readonly">(<select v-model.number="model.reportMonth" class="month-sel">
              <option v-for="m in 12" :key="m" :value="m">{{ m }}月</option>
            </select>)</span><span v-else>({{ model.reportMonth }}月)</span>
        </div>
        <div class="cover-form">
          <div class="cover-row">
            <div class="cover-label">存档部门：</div>
            <div class="cover-line">
              <input v-if="!readonly" v-model="model.archiveDept" placeholder="请输入" />
              <span v-else class="static">{{ model.archiveDept }}</span>
            </div>
          </div>
          <div class="cover-row">
            <div class="cover-label">存档日期：</div>
            <div class="cover-line">
              <input v-if="!readonly" v-model="model.archiveDate" type="date" />
              <span v-else class="static">{{ model.archiveDate }}</span>
            </div>
          </div>
          <div class="cover-row">
            <div class="cover-label">存档人：</div>
            <div class="cover-line">
              <input v-if="!readonly" v-model="model.archiver" placeholder="请输入" />
              <span v-else class="static">{{ model.archiver }}</span>
            </div>
          </div>
          <div class="cover-row">
            <div class="cover-label">审核人：</div>
            <div class="cover-line">
              <input v-if="!readonly" v-model="model.reviewer" placeholder="请输入" />
              <span v-else class="static">{{ model.reviewer }}</span>
            </div>
          </div>
          <div v-if="model.oppo" class="cover-row">
            <div class="cover-label">OPPO审核人：</div>
            <div class="cover-line">
              <input v-if="!readonly" v-model="model.oppoReviewer" placeholder="请输入" />
              <span v-else class="static">{{ model.oppoReviewer }}</span>
            </div>
          </div>
        </div>
      </div>
      <div class="page-footer">
        <span>{{ footerLeft }}</span>
        <span>第 <span class="pn"></span> 页 / 共 <span class="pt"></span> 页</span>
      </div>
    </div>

    <!-- ==================== 维保记录表 ==================== -->
    <div class="page">
      <div class="page-header">
        <img v-if="logo" :src="logo" alt="logo" />
        <div v-else class="brand-fallback">综合设施管理 IFM</div>
      </div>
      <div class="page-body">
        <div class="record-title">
          <span class="title-blank">
            <input v-if="!readonly" v-model="model.titlePrefix" />
            <span v-else class="static">{{ model.titlePrefix || '　' }}</span>
          </span>维保检查记录表<span v-if="!readonly">(<select v-model.number="model.reportMonth" class="month-sel">
              <option v-for="m in 12" :key="m" :value="m">{{ m }}月</option>
            </select>)</span><span v-else>({{ model.reportMonth }}月)</span>
        </div>
        <div class="meta-line">
          <span>编号：<b>{{ model.docNo }}</b></span>
          <span>版本：<b>{{ model.docVersion }}</b></span>
          <span>生效日期：{{ model.effDate }}</span>
          <span>序号：<input v-if="!readonly" v-model="model.seq" /><span v-else>{{ model.seq }}</span></span>
        </div>
        <table class="form">
          <tr>
            <td class="lab" style="width: 22mm">设备编号</td>
            <td><input v-if="!readonly" v-model="model.devNo" placeholder="如 A-Q" /><span v-else>{{ model.devNo }}</span></td>
            <td class="lab" style="width: 18mm">设备名称</td>
            <td><input v-if="!readonly" v-model="model.devName" placeholder="如 客运电梯" /><span v-else>{{ model.devName }}</span></td>
            <td class="lab" style="width: 20mm">型号/规格</td>
            <td><input v-if="!readonly" v-model="model.devModel" /><span v-else>{{ model.devModel }}</span></td>
          </tr>
          <tr>
            <td class="lab">设备位置</td>
            <td><input v-if="!readonly" v-model="model.devLoc" placeholder="如 成都 oppo 大厦" /><span v-else>{{ model.devLoc }}</span></td>
            <td class="lab">保养类别</td>
            <td><input v-if="!readonly" v-model="model.careType" /><span v-else>{{ model.careType }}</span></td>
            <td class="lab">保养时间</td>
            <td><input v-if="!readonly" v-model="model.careTime" placeholder="如 3.02-3.03" /><span v-else>{{ model.careTime }}</span></td>
          </tr>
          <tr>
            <td class="lab">设备责任人</td>
            <td><input v-if="!readonly" v-model="model.owner" /><span v-else>{{ model.owner }}</span></td>
            <td class="lab">维保单位</td>
            <td><input v-if="!readonly" v-model="model.vendor" /><span v-else>{{ model.vendor }}</span></td>
            <td class="lab">维保人</td>
            <td><input v-if="!readonly" v-model="model.worker" /><span v-else>{{ model.worker }}</span></td>
          </tr>
          <tr>
            <td class="lab vtop">检查（保养）内容：</td>
            <td class="vtop" colspan="5" style="height: auto; padding: 2mm">
              <div class="content-clip">
                <div style="font-size: 10pt; line-height: 2">
                  <template v-if="!readonly">
                    <span v-for="(t, i) in model.items" :key="i">{{ i + 1 }}、{{ t }}（　　）<br /></span>
                  </template>
                  <template v-else>
                    <span v-for="(t, i) in readonlyItems" :key="i">{{ i + 1 }}、{{ t }}（　　）<br /></span>
                  </template>
                </div>
                <div v-if="!readonly" class="extra-items">
                  <div v-for="(v, i) in model.extraItems" :key="i" class="extra-row">
                    <input
                      v-model="model.extraItems[i]"
                      placeholder="＋ 可补充其他检查项"
                      @focus="onExtraFocus(i)"
                    />
                    <button
                      v-if="model.extraItems.length > 1"
                      class="rm"
                      title="删除此行"
                      @click="removeExtra(i)"
                    >
                      ✕
                    </button>
                  </div>
                </div>
              </div>
            </td>
          </tr>
          <tr>
            <td class="lab vtop">维修（保养）材料：</td>
            <td class="vtop" colspan="5" style="height: auto; min-height: 12mm; padding: 2mm">
              <textarea v-if="!readonly" v-model="model.materials" rows="2"></textarea>
              <div v-else style="font-size: 10pt; line-height: 1.6; white-space: pre-wrap">{{ model.materials }}</div>
            </td>
          </tr>
          <tr>
            <td class="lab vtop">试运行（检查）记录</td>
            <td class="vtop" colspan="5" style="height: auto; min-height: 14mm; padding: 2mm">
              <textarea v-if="!readonly" v-model="model.testRun" rows="3" placeholder="无异常"></textarea>
              <div v-else style="font-size: 10pt; line-height: 1.6; white-space: pre-wrap">{{ model.testRun }}</div>
            </td>
          </tr>
          <tr>
            <td class="lab vtop">备注：</td>
            <td class="vtop" colspan="5" style="height: auto; padding: 2mm">
              <input v-if="!readonly" v-model="model.remark" /><span v-else style="font-size: 10pt">{{ model.remark }}</span>
            </td>
          </tr>
        </table>
        <div class="sign-row">
          <span class="cell">审核：<input v-if="!readonly" v-model="model.reviewer" /><span v-else>{{ model.reviewer }}</span></span>
          <span class="cell">日期：<input v-if="!readonly" v-model="model.reviewDate" type="date" /><span v-else>{{ model.reviewDate }}</span></span>
        </div>
      </div>
      <div class="page-footer">
        <span>{{ footerLeft }}</span>
        <span>第 <span class="pn"></span> 页 / 共 <span class="pt"></span> 页</span>
      </div>
    </div>

    <!-- ==================== 照片页 ==================== -->
    <div v-for="(pp, pi) in model.photoPages" :key="'p' + pi" class="page">
      <div class="page-header">
        <img v-if="logo" :src="logo" alt="logo" />
        <div v-else class="brand-fallback">综合设施管理 IFM</div>
      </div>
      <div class="page-body">
        <div class="photo-page-title">现场检查维保照片</div>
        <div class="photo-grid" :class="{ single: pp.type === 'single' }">
          <div
            v-for="(slot, si) in pp.slots"
            :key="'s' + si"
            class="photo-slot"
            :class="{ single: pp.type === 'single' }"
          >
            <button
              v-if="!readonly && photos[pi + '-' + si]"
              class="slot-del"
              title="清除照片"
              @click="$emit('clear-photo', pi, si)"
            >
              ✕
            </button>
            <div class="imgbox">
              <img v-if="photos[pi + '-' + si]" :src="photos[pi + '-' + si]" />
              <div
                v-else-if="!readonly"
                class="empty"
                @click="$emit('pick-photo', pi, si)"
              >
                <div class="plus">＋</div>
                <div>点击上传照片</div>
                <div style="font-size: 9pt">JPG / PNG</div>
              </div>
            </div>
            <div class="photo-cap">
              <input v-if="!readonly" v-model="slot.cap" placeholder="照片说明（可留空）" />
              <div v-else class="static">{{ slot.cap }}</div>
            </div>
          </div>
        </div>
      </div>
      <div class="page-footer">
        <span>{{ footerLeft }}</span>
        <span>第 <span class="pn"></span> 页 / 共 <span class="pt"></span> 页</span>
      </div>
      <button v-if="!readonly" class="page-del" title="删除本页" @click="$emit('del-page', pi)">🗑</button>
    </div>
  </div>
</template>

<script setup>
import { computed, nextTick, onMounted, onUpdated, ref } from 'vue'

const props = defineProps({
  model: { type: Object, required: true },
  photos: { type: Object, default: () => ({}) },
  readonly: { type: Boolean, default: false },
  logo: { type: String, default: '' },
  footerLeft: { type: String, default: '工程运维 · 设备设施维保' },
  maxExtraItems: { type: Number, default: 20 }
})

const emit = defineEmits(['pick-photo', 'clear-photo', 'del-page', 'extra-change'])
const root = ref(null)

/** 只读态（预览）：模板检查项 + 非空补充项，连续编号 */
const readonlyItems = computed(() => {
  const extra = (props.model.extraItems || []).map((s) => (s || '').trim()).filter(Boolean)
  return [...(props.model.items || []), ...extra]
})

/** 聚焦最后一条补充项时自动补一行空行 */
function onExtraFocus(i) {
  if (props.readonly) return
  const list = props.model.extraItems
  if (i === list.length - 1 && list.length < props.maxExtraItems) {
    list.push('')
    nextTick(() => emit('extra-change'))
  }
}

function removeExtra(i) {
  props.model.extraItems.splice(i, 1)
  if (!props.model.extraItems.length) props.model.extraItems.push('')
  emit('extra-change')
}

/** 页脚页码：每次渲染后按实际页数回填 */
function renumber() {
  if (!root.value) return
  const pages = root.value.querySelectorAll('.page')
  pages.forEach((p, i) => {
    const pn = p.querySelector('.pn')
    const pt = p.querySelector('.pt')
    if (pn) pn.textContent = i + 1
    if (pt) pt.textContent = pages.length
  })
}

onMounted(() => nextTick(renumber))
onUpdated(() => nextTick(renumber))

defineExpose({ root, renumber })
</script>
