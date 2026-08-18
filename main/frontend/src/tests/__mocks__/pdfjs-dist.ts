export class TextLayer { container: HTMLElement; constructor(opts: { container: HTMLElement }) { this.container = opts.container; } render(): Promise<void> { return Promise.resolve(); } cancel(): void { } }
export class PageViewport {}
export class PDFDocumentProxy {}
export class PDFPageProxy {}
export class RenderTask {}
export default { TextLayer, PageViewport, PDFDocumentProxy, PDFPageProxy, RenderTask };
