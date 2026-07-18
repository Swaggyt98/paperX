export function validatePdfFile(file: Pick<File, "name" | "type">): string | null {
  const hasPdfType = file.type.toLowerCase() === "application/pdf";
  const hasPdfExtension = file.name.toLowerCase().endsWith(".pdf");
  const hasAnyExtension = /\.[^.]+$/.test(file.name);
  const hasUnreliableType = file.type === "" || file.type === "application/octet-stream";

  if (hasPdfType && (!hasAnyExtension || hasPdfExtension)) {
    return null;
  }

  return hasPdfExtension && hasUnreliableType ? null : "只能上传 PDF 文件";
}
