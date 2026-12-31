const MAX_SIZE = 5 * 1024 * 1024
const MAX_SIDE = 1024
const MAX_ENCODED = 800_000
const MAX_PIXELS = 24_000_000

/** 原始用户照片仍保存在浏览器；只有主动诊断时才发送经 Canvas 重编码的临时副本。 */
export function validateAssistantPhoto(file: File) {
  if (!file.size || file.size > MAX_SIZE) return '每张照片须小于或等于 5 MiB'
  if (!/\.(jpe?g|png|webp)$/i.test(file.name) || !/^image\/(jpeg|png|webp)$/i.test(file.type))
    return '请选择 JPG、PNG 或 WebP 照片'
  return ''
}

export async function encodeAssistantPhoto(file: File): Promise<string> {
  const error = validateAssistantPhoto(file)
  if (error) throw new Error(error)
  // Canvas 重编码不传递 EXIF、文件名或原始图片数据；限制解码尺寸和上传体积。
  const image = await createImageBitmap(file)
  try {
    if (image.width * image.height > MAX_PIXELS) throw new Error('照片尺寸过大，请压缩后重新选择')
    const scale = Math.min(1, MAX_SIDE / Math.max(image.width, image.height))
    const canvas = document.createElement('canvas')
    canvas.width = Math.max(1, Math.round(image.width * scale))
    canvas.height = Math.max(1, Math.round(image.height * scale))
    const ctx = canvas.getContext('2d', { alpha: false })
    if (!ctx) throw new Error('浏览器无法处理该照片，请改为文字描述')
    ctx.drawImage(image, 0, 0, canvas.width, canvas.height)
    const jpg = canvas.toDataURL('image/jpeg', 0.64)
    if (!jpg.startsWith('data:image/jpeg;base64,') || jpg.length > MAX_ENCODED)
      throw new Error('照片压缩后仍过大，请重新选择')
    return jpg
  } finally {
    image.close()
  }
}
