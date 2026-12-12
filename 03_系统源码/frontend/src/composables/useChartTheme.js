/**
 * 图表主题色：从 CSS 设计令牌读取，避免在各图表组件里硬编码 hex，
 * 后续调整令牌（含暗色主题）时图表随主题统一变化。
 */
export function useChartTheme() {
  const style = getComputedStyle(document.documentElement)
  const v = (name, fallback) => style.getPropertyValue(name).trim() || fallback

  return {
    /* 文字 */
    text: v('--ink-500', '#64748b'),
    textStrong: v('--ink-700', '#334155'),
    title: v('--ink-900', '#0f172a'),
    /* 轴线 / 分割线 */
    line: v('--ink-300', '#cbd5e1'),
    split: v('--line-light', '#f0f3f8'),
    /* 卡片底色（环图扇区描边与底色分离用） */
    surface: v('--surface', '#ffffff'),
    /* 斑马纹/奇偶底色（热力图分块背景） */
    surfaceAlt: v('--bg-subtle', '#f7f8fa'),
    /* 品牌浅色（热力图低值端） */
    brandLight: v('--brand-100', '#fbe2da'),
    /* 语义与品牌 */
    brand: v('--brand-500', '#3b62ea'),
    brandDeep: v('--brand-700', '#2544c4'),
    success: v('--success', '#067647'),
    warning: v('--warning', '#b54708'),
    danger: v('--danger', '#b42318'),
    violet: v('--violet', '#5b3fd6'),
    info: v('--info', '#5b6b82'),
    gray: v('--ink-300', '#cbd5e1'),
    /* 环图分类色板：品牌 + 语义 + 中性，顺序与状态映射对齐 */
    palette: [
      v('--brand-500', '#3b62ea'),
      v('--success', '#067647'),
      v('--warning', '#b54708'),
      v('--danger', '#b42318'),
      v('--violet', '#5b3fd6'),
      v('--info', '#5b6b82'),
      v('--brand-700', '#2544c4'),
      v('--ink-800', '#1e293b')
    ]
  }
}
