export const MAX_TOTAL_UPLOAD_SIZE = 200 * 1024 * 1024; // 200 MB

export function validatePdfFile(file: Pick<File, "name" | "type" | "size">): string | null {
  const hasPdfType = file.type.toLowerCase() === "application/pdf";
  const hasPdfExtension = file.name.toLowerCase().endsWith(".pdf");
  const hasAnyExtension = /\.[^.]+$/.test(file.name);
  const hasUnreliableType = file.type === "" || file.type === "application/octet-stream";

  if (!(hasPdfType && (!hasAnyExtension || hasPdfExtension)) && !(hasPdfExtension && hasUnreliableType)) {
    return "\u53ea\u80fd\u4e0a\u4f20 PDF \u6587\u4ef6";
  }

  if (file.size > MAX_TOTAL_UPLOAD_SIZE) {
    return "\u5355\u4e2a\u6587\u4ef6\u8d85\u8fc7 200 MB \u9650\u5236";
  }

  return null;
}

export function validateMultiFiles(files: File[]): string | null {
  if (files.length === 0) {
    return "\u8bf7\u9009\u62e9\u6587\u4ef6";
  }

  for (const file of files) {
    const error = validatePdfFile(file);
    if (error) {
      return `"${file.name}" \u4e0d\u7b26\u5408\u8981\u6c42\uff1a${error}`;
    }
  }

  const totalSize = files.reduce((sum, f) => sum + f.size, 0);
  if (totalSize > MAX_TOTAL_UPLOAD_SIZE) {
    const mb = (totalSize / (1024 * 1024)).toFixed(1);
    return `\u6240\u9009\u6587\u4ef6\u603b\u5927\u5c0f ${mb} MB\uff0c\u8d85\u8fc7 200 MB \u9650\u5236`;
  }

  return null;
}
