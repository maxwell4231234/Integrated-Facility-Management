import request, { download } from '@/utils/request'

// ---------- 元数据 / 概览 ----------
export const meta = () => request.get('/inventory/meta')
export const dashboard = () => request.get('/inventory/dashboard')

// ---------- 库房 ----------
export const warehousePage = (params) => request.get('/inventory/warehouses', { params })
export const warehouseAll = () => request.get('/inventory/warehouses/all')
export const warehouseCreate = (data) => request.post('/inventory/warehouses', data)
export const warehouseUpdate = (id, data) => request.put(`/inventory/warehouses/${id}`, data)
export const warehouseDelete = (id) => request.delete(`/inventory/warehouses/${id}`)

// ---------- 货位 ----------
export const locationList = (warehouseId) => request.get('/inventory/locations', { params: { warehouseId } })
export const locationCreate = (data) => request.post('/inventory/locations', data)
export const locationUpdate = (id, data) => request.put(`/inventory/locations/${id}`, data)
export const locationDelete = (id) => request.delete(`/inventory/locations/${id}`)

// ---------- 分类 ----------
export const categoryTree = () => request.get('/inventory/categories')
export const categoryCreate = (data) => request.post('/inventory/categories', data)
export const categoryUpdate = (id, data) => request.put(`/inventory/categories/${id}`, data)
export const categoryDelete = (id) => request.delete(`/inventory/categories/${id}`)

// ---------- 供应商 ----------
export const supplierPage = (params) => request.get('/inventory/suppliers', { params })
export const supplierAll = () => request.get('/inventory/suppliers/all')
export const supplierCreate = (data) => request.post('/inventory/suppliers', data)
export const supplierUpdate = (id, data) => request.put(`/inventory/suppliers/${id}`, data)
export const supplierDelete = (id) => request.delete(`/inventory/suppliers/${id}`)

// ---------- 物料 ----------
export const materialPage = (params) => request.get('/inventory/materials', { params })
export const materialGet = (id) => request.get(`/inventory/materials/${id}`)
export const materialCreate = (data) => request.post('/inventory/materials', data)
export const materialUpdate = (id, data) => request.put(`/inventory/materials/${id}`, data)
export const materialDelete = (id) => request.delete(`/inventory/materials/${id}`)
export const materialExport = (params) => download('/inventory/materials/export', params, '物料档案.xlsx')
export const materialTemplate = () => download('/inventory/materials/template', {}, '物料档案导入模板.xlsx')
export const materialImport = (file, overwrite) => {
  const form = new FormData()
  form.append('file', file)
  return request.post('/inventory/materials/import', form, { params: { overwrite } })
}

// ---------- 出入库单 ----------
export const orderPage = (params) => request.get('/inventory/orders', { params })
export const orderGet = (id) => request.get(`/inventory/orders/${id}`)
export const orderCreate = (data) => request.post('/inventory/orders', data)
export const orderConfirm = (id) => request.post(`/inventory/orders/${id}/confirm`)
export const orderReverse = (id) => request.post(`/inventory/orders/${id}/reverse`)
export const orderVoid = (id) => request.post(`/inventory/orders/${id}/void`)

// ---------- 库存 ----------
export const stockPage = (params) => request.get('/inventory/stocks', { params })
export const stockFlows = (params) => request.get('/inventory/stocks/flows', { params })
export const stockAvailable = (materialId, qty) => request.get('/inventory/stocks/available', { params: { materialId, qty } })

// ---------- 盘点 ----------
export const checkPage = (params) => request.get('/inventory/checks', { params })
export const checkGet = (id) => request.get(`/inventory/checks/${id}`)
export const checkCreate = (data) => request.post('/inventory/checks', data)
export const checkUpdateItems = (id, data) => request.put(`/inventory/checks/${id}/items`, data)
export const checkSubmit = (id) => request.post(`/inventory/checks/${id}/submit`)
