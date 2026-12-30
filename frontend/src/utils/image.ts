const RE_ENCODED_TYPES = ["image/jpeg", "image/png"];

/** Long enough for a full screen; a phone photo is several times larger. */
const LONGEST_SIDE = 1920;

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
    const blob = await new Promise<Blob | null>((resolve) => canvas.toBlob(resolve, file.type, 0.9));
    if (!blob || blob.type !== file.type) throw new Error("Image could not be re-encoded");
    return new File([blob], file.name, { type: file.type });
  } finally {
    bitmap.close();
  }
}
