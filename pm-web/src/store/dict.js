import { defineStore } from 'pinia'
import { dictAll } from '@/api/system'

export const useDictStore = defineStore('dict', {
  state: () => ({
    map: {},
    loaded: false
  }),
  actions: {
    async load(force = false) {
      if (this.loaded && !force) return
      try {
        this.map = (await dictAll()) || {}
        this.loaded = true
      } catch (e) {
        this.map = {}
      }
    },
    options(type) {
      return (this.map[type] || []).map((d) => ({ label: d.dictLabel, value: d.dictCode }))
    },
    label(type, code) {
      const hit = (this.map[type] || []).find((d) => d.dictCode === code)
      return hit ? hit.dictLabel : code || ''
    }
  }
})
