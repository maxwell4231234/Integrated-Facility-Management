import { defineStore } from 'pinia'
import { meta as fetchMeta } from '@/api/maintenance'

/** 维保枚举字典：系统/方式/周期/状态，全站共用一份，只拉一次 */
export const useMaintMetaStore = defineStore('maintMeta', {
  state: () => ({
    loaded: false,
    systems: [],
    modes: [],
    cycles: [],
    statuses: [],
    attachKinds: [],
    defaultAnchor: 12
  }),
  actions: {
    async load(force = false) {
      if (this.loaded && !force) return
      const data = await fetchMeta()
      this.systems = data.systems || []
      this.modes = data.modes || []
      this.cycles = data.cycles || []
      this.statuses = data.statuses || []
      this.attachKinds = data.attachKinds || []
      this.defaultAnchor = data.defaultAnchor || 12
      this.loaded = true
    },
    labelOf(list, value) {
      const hit = (list || []).find((x) => x.value === value)
      return hit ? hit.label : value || ''
    }
  }
})
