/**
 * 触发浏览器下载。
 * 附件走受控下载接口，必须带 Authorization 头，所以不能直接用 <a href>。
 */
export function saveBlob(blob, fileName) {
  const url = window.URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = fileName || 'attachment'
  document.body.appendChild(link)
  link.click()
  document.body.removeChild(link)
  window.URL.revokeObjectURL(url)
}
