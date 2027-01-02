import request, { download } from '@/utils/request'

// ---------- 元数据 ----------
export const energyMeta = () => request.get('/energy/meta')

// ---------- 月度能耗 ----------
export const recordYear = (params) => request.get('/energy/records', { params })
export const recordMonth = (params) => request.get('/energy/records/month', { params })
export const recordMonthSave = (data) => request.post('/energy/records/month', data)
export const recordMonthClear = (params) => request.delete('/energy/records/month', { params })
export const recordExport = (params) => download('/energy/records/export', params, `能源月度台账_${params?.year ?? ''}.xlsx`)
export const recordTemplate = () => download('/energy/records/template', {}, '能源月度能耗导入模板.xlsx')
export const recordImport = (file, overwrite) => {
  const form = new FormData()
  form.append('file', file)
  return request.post('/energy/records/import', form, { params: { overwrite } })
}

// ---------- 费用预算 ----------
export const budgetMatrix = (params) => request.get('/energy/budgets', { params })
export const budgetSave = (data) => request.put('/energy/budgets', data)
export const budgetFill = (data) => request.post('/energy/budgets/fill', data)
export const budgetClear = (params) => request.delete('/energy/budgets', { params })
export const budgetExport = (params) => download('/energy/budgets/export', params, `能源预算_${params?.year ?? ''}.xlsx`)

// ---------- 分析 ----------
export const energyAnalysis = (params) => request.get('/energy/analysis', { params })
export const analysisExport = (params) => download('/energy/analysis/export', params, `能源年度汇总_${params?.year ?? ''}.xlsx`)
