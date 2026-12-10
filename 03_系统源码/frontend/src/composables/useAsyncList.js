import { onMounted, ref } from 'vue'

/**
 * 统一的异步列表状态层：加载中 / 失败 / 空 / 成功四态。
 *
 * 用法：
 *   const { loading, error, items, reload } = useAsyncList(() => api.list())
 *  - fetcher 返回数组时自动写入 items；返回 { items, total, page, pageSize } 这类
 *    分页对象时请在 then 里自行赋值，本组合式函数只负责 loading/error 与重试。
 *  - error 为 true 时模板应渲染“加载失败 + 重试”，不得再把失败当成“暂无数据”。
 */
export function useAsyncList(fetcher, { immediate = true } = {}) {
  const loading = ref(false)
  const error = ref(false)
  const items = ref([])

  async function reload() {
    loading.value = true
    error.value = false
    try {
      const res = await fetcher()
      const payload = res?.data ?? res
      if (Array.isArray(payload)) {
        items.value = payload
      } else if (payload && Array.isArray(payload.items)) {
        items.value = payload.items
      }
      return res
    } catch (e) {
      error.value = true
      throw e
    } finally {
      loading.value = false
    }
  }

  onMounted(() => {
    if (immediate) reload()
  })

  return { loading, error, items, reload }
}
