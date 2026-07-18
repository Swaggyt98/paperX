export function validatePdfFile(file: Pick<File, "name" | "type">): string | null {
  const hasPdfType = file.type === "application/pdf";
  const hasPdfExtension = file.name.toLowerCase().endsWith(".pdf");

  return hasPdfType || hasPdfExtension ? null : "只能上传 PDF 文件";
}
