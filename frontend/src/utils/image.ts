const RE_ENCODED_TYPES = ["image/jpeg", "image/png"];

/** Long enough for a full screen; a phone photo is several times larger. */
const LONGEST_SIDE = 1920;

const JPEG_QUALITY = 0.82;

/** Null when the browser cannot make this type; it then gives another one. */
async function encode(canvas: HTMLCanvasElement, type: string): Promise<Blob | null> {
  const blob = await new Promise<Blob | null>((resolve) => canvas.toBlob(resolve, type, JPEG_QUALITY));
  return blob?.type === type ? blob : null;
}

function isOpaque(context: CanvasRenderingContext2D, { width, height }: HTMLCanvasElement) {
  const pixels = context.getImageData(0, 0, width, height).data;
  for (let alpha = 3; alpha < pixels.length; alpha += 4) if (pixels[alpha] !== 255) return false;
  return true;
}

/**
 * Attachments are public, and a photo's metadata can hold where it was taken. Drawing the pixels
 * again keeps only the image, no larger than a screen needs. Throws when that is not possible, so the original is never uploaded.
 */
export async function withoutPhotoMetadata(file: File): Promise<File> {
  if (!RE_ENCODED_TYPES.includes(file.type)) return file;
  const bitmap = await createImageBitmap(file);
  try {
    const canvas = document.createElement("canvas");
    const scale = Math.min(1, LONGEST_SIDE / Math.max(bitmap.width, bitmap.height));
    canvas.width = Math.round(bitmap.width * scale);
    canvas.height = Math.round(bitmap.height * scale);
    const context = canvas.getContext("2d");
    if (!context) throw new Error("Canvas is not available");
    context.drawImage(bitmap, 0, 0, canvas.width, canvas.height);
    let blob = await encode(canvas, file.type);
    if (!blob) throw new Error("Image could not be re-encoded");
    // A photo saved as PNG is many times larger than as JPEG, which has no transparency.
    if (file.type === "image/png" && isOpaque(context, canvas)) {
      const jpeg = await encode(canvas, "image/jpeg");
      if (jpeg && jpeg.size < blob.size) blob = jpeg;
    }
    return new File([blob], file.name, { type: blob.type });
  } finally {
    bitmap.close();
  }
}
