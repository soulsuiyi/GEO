import { ref } from 'vue'
import { request } from './request.js'

export function useListPage(size = 20) {
  const rows = ref([])
  const page = ref(1)
  const total = ref(0)

  function reset() {
    rows.value = []
    page.value = 1
    total.value = 0
  }

  async function load(path, config, filters = {}, requested = page.value) {
    const read = number => request.get(path, { ...config, params: { ...filters, page: number, size } })
    let { data } = await read(requested)
    // 审核或筛选变更后，原最后一页可能没有记录。
    const lastPage = Math.max(1, Math.ceil(data.total / size))
    if (requested > lastPage) {
      ({ data } = await read(lastPage))
    }
    rows.value = data.items
    total.value = data.total
    page.value = data.page
  }

  return { rows, page, total, size, reset, load }
}
