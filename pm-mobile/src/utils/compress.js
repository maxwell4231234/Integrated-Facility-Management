/**
 * 现场照片压缩：长边压到 1600、体积压到 300KB 以内，输出 JPEG。
 *
 * 为什么必须在客户端压：
 *   现场是内网 + 手机流量，一张 4MB 的原图传上去要十几秒，弱网下直接超时；
 *   而取证只要求看清铭牌和读数，长边 1600 足够。
 *
 * 安全底线：**任何一步失败都返回原图**。宁可传大一点，也不能因为压缩失败把
 * 取证照片弄丢 —— 照片丢了，这单点检等于白做。
 */

const DEFAULTS = { maxEdge: 1600, maxBytes: 300 * 1024 }

export async function compressImage(file, opts = {}) {
  const { maxEdge, maxBytes } = { ...DEFAULTS, ...opts }
  if (!file || !/^image\//.test(file.type || '')) return file

  // createImageBitmap 能按 EXIF 摆正方向；老 WebView 没有就退回 <img>
  let source
  let width
  let height
  let cleanup = () => {}
  try {
    if (typeof createImageBitmap === 'function') {
      source = await createImageBitmap(file, { imageOrientation: 'from-image' })
      width = source.width
      height = source.height
      cleanup = () => source.close?.()
    } else {
      const img = await loadImage(file)
      source = img
      width = img.naturalWidth
      height = img.naturalHeight
    }
  } catch {
    return file
  }

  try {
    const baseScale = Math.min(1, maxEdge / Math.max(width, height))
    let scale = baseScale
    let best = null

    // 先降质量，降到底还超标再缩尺寸（缩尺寸掉清晰度更快，放后面）
    for (let round = 0; round < 4; round += 1) {
      const canvas = drawToCanvas(source, Math.round(width * scale), Math.round(height * scale))
      let quality = 0.82
      let blob = await canvasToBlob(canvas, quality)
      while (blob && blob.size > maxBytes && quality > 0.5) {
        quality -= 0.08
        blob = await canvasToBlob(canvas, quality)
      }
      if (!blob) return file
      best = blob
      if (blob.size <= maxBytes) break
      scale *= 0.8
    }

    // 原本就已经又小又够用：别二次编码，白掉一次画质
    if (!best || (baseScale === 1 && best.size >= file.size)) return file

    return new File([best], jpgName(file.name), {
      type: 'image/jpeg',
      lastModified: Date.now()
    })
  } catch {
    return file
  } finally {
    cleanup()
  }
}

function drawToCanvas(source, w, h) {
  const canvas = document.createElement('canvas')
  canvas.width = Math.max(1, w)
  canvas.height = Math.max(1, h)
  const ctx = canvas.getContext('2d')
  ctx.drawImage(source, 0, 0, canvas.width, canvas.height)
  return canvas
}

function canvasToBlob(canvas, quality) {
  return new Promise((resolve) => {
    canvas.toBlob((blob) => resolve(blob), 'image/jpeg', quality)
  })
}

function loadImage(file) {
  return new Promise((resolve, reject) => {
    const url = URL.createObjectURL(file)
    const img = new Image()
    img.onload = () => {
      URL.revokeObjectURL(url)
      resolve(img)
    }
    img.onerror = () => {
      URL.revokeObjectURL(url)
      reject(new Error('图片解码失败'))
    }
    img.src = url
  })
}

function jpgName(name) {
  const base = String(name || 'photo').replace(/\.[^.]+$/, '')
  return `${base || 'photo'}.jpg`
}
