import { expect, test, type Page, type Route } from "@playwright/test";
import { readFileSync } from "node:fs";
import { resolve } from "node:path";

const ACTIVE_ACCESS_TOKEN = [
  "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9",
  "eyJleHAiOjQxMDI0NDQ4MDB9",
  "signature",
].join(".");

type BrowserFixture = {
  pageCount: number;
  mediaBox: [number, number, number, number];
  pageBox: [number, number, number, number];
  pageWidth: number;
  pageHeight: number;
  targetPage: number;
  targetLines: [string, string];
  fontSize: number;
  textOrigin: [number, number];
  lineGap: number;
  expectedLocation: {
    pageNo: number;
    pageBox: [number, number, number, number];
    pageWidth: number;
    pageHeight: number;
    sourceRotation: number;
    lineRects: [[number, number, number, number], [number, number, number, number]];
  };
};

const FIXTURE = JSON.parse(readFileSync(resolve(
  process.cwd(),
  "../ai-service/fixtures/pdf-citation-highlight.json",
), "utf8")) as BrowserFixture;
const {
  pageWidth: PAGE_WIDTH,
  pageHeight: PAGE_HEIGHT,
  targetPage: TARGET_PAGE,
  targetLines: TARGET_LINES,
  expectedLocation: TARGET_LOCATION,
} = FIXTURE;

test.setTimeout(180_000);

function createPdf(pageCount: number) {
  const objects: string[] = [];
  const setObject = (id: number, value: string) => { objects[id] = value; };
  const glyphNames = { " ": "space", A: "A", E: "E", G: "G", I: "I", L: "L", N: "N", O: "O", R: "R", T: "T", W: "W" };
  const differences = Object.entries(glyphNames).map(([character, name]) => `${character.charCodeAt(0)} /${name}`).join(" ");
  const charProcs = Object.values(glyphNames).map((name) => `/${name} 4 0 R`).join(" ");
  const widths = Array.from({ length: 58 }, () => "500").join(" ");
  const pageIds = Array.from({ length: pageCount }, (_, index) => 5 + index * 2);

  setObject(1, "<< /Type /Catalog /Pages 2 0 R >>");
  setObject(2, `<< /Type /Pages /Count ${pageCount} /Kids [${pageIds.map((id) => `${id} 0 R`).join(" ")}] >>`);
  setObject(3, `<< /Type /Font /Subtype /Type3 /Name /F1 /FontBBox [0 -200 500 800] /FontMatrix [0.001 0 0 0.001 0 0] /CharProcs << ${charProcs} >> /Encoding << /Type /Encoding /Differences [${differences}] >> /FirstChar 32 /LastChar 89 /Widths [${widths}] /Resources << >> >>`);
  setObject(4, "<< /Length 8 >>\nstream\n500 0 d0\nendstream");

  for (let index = 0; index < pageCount; index += 1) {
    const pageNumber = index + 1;
    const pageId = pageIds[index];
    const contentId = pageId + 1;
    const content = pageNumber === TARGET_PAGE
      ? `BT /F1 ${FIXTURE.fontSize} Tf ${FIXTURE.textOrigin[0]} ${FIXTURE.textOrigin[1]} Td (${TARGET_LINES[0]}) Tj 0 -${FIXTURE.lineGap} Td (${TARGET_LINES[1]}) Tj ET`
      : "";
    setObject(pageId, `<< /Type /Page /Parent 2 0 R /MediaBox [${FIXTURE.mediaBox.join(" ")}] /CropBox [${FIXTURE.pageBox.join(" ")}] /Resources << /Font << /F1 3 0 R >> >> /Contents ${contentId} 0 R >>`);
    setObject(contentId, `<< /Length ${Buffer.byteLength(content, "ascii")} >>\nstream\n${content}\nendstream`);
  }

  const chunks = [Buffer.from("%PDF-1.7\n%PaperX\n", "ascii")];
  const offsets = [0];
  let size = chunks[0].length;
  for (let id = 1; id < objects.length; id += 1) {
    offsets[id] = size;
    const chunk = Buffer.from(`${id} 0 obj\n${objects[id]}\nendobj\n`, "ascii");
    chunks.push(chunk);
    size += chunk.length;
  }
  const xrefOffset = size;
  chunks.push(Buffer.from([
    `xref\n0 ${objects.length}\n`,
    "0000000000 65535 f \n",
    ...offsets.slice(1).map((offset) => `${String(offset).padStart(10, "0")} 00000 n \n`),
    `trailer\n<< /Size ${objects.length} /Root 1 0 R >>\nstartxref\n${xrefOffset}\n%%EOF\n`,
  ].join(""), "ascii"));
  return Buffer.concat(chunks);
}

async function fulfillJson(route: Route, body: unknown) {
  await route.fulfill({ status: 200, contentType: "application/json", body: JSON.stringify(body) });
}

async function mockPaper(page: Page, paperId: number, pageCount: number, withCitation: boolean) {
  const pdf = createPdf(pageCount);
  await page.addInitScript((token) => localStorage.setItem("paperx.accessToken", token), ACTIVE_ACCESS_TOKEN);
  await page.route(new RegExp(`/api/v1/papers/${paperId}$`), (route) => fulfillJson(route, {
    paper: {
      id: paperId,
      knowledgeBaseId: 3001,
      originalFilename: `fixture-${pageCount}-pages.pdf`,
      status: "PARSED",
      pageCount,
    },
    paragraphs: [],
    card: null,
  }));
  await page.route(new RegExp(`/api/v1/papers/${paperId}/file$`), async (route) => {
    expect(route.request().headers().authorization).toBe(`Bearer ${ACTIVE_ACCESS_TOKEN}`);
    const range = route.request().headers().range;
    if (!range) {
      await route.fulfill({
        status: 200,
        body: pdf,
        headers: {
          "accept-ranges": "bytes",
          "content-length": String(pdf.length),
          "content-type": "application/pdf",
        },
      });
      return;
    }
    const match = /^bytes=(\d+)-(\d*)$/.exec(range);
    if (!match) throw new Error(`Unexpected PDF Range header: ${range}`);
    const start = Number(match[1]);
    const end = match[2] ? Math.min(Number(match[2]), pdf.length - 1) : pdf.length - 1;
    await route.fulfill({
      status: 206,
      body: pdf.subarray(start, end + 1),
      headers: {
        "accept-ranges": "bytes",
        "content-length": String(end - start + 1),
        "content-range": `bytes ${start}-${end}/${pdf.length}`,
        "content-type": "application/pdf",
      },
    });
  });
  if (withCitation) {
    await page.route(/\/api\/v1\/citations\/6301$/, (route) => fulfillJson(route, {
      citationId: 6301,
      quoteText: TARGET_LINES.join("\n"),
      paperId,
      paperTitle: `fixture-${pageCount}-pages.pdf`,
      paragraphId: 7001,
      pageNo: TARGET_PAGE,
      location: TARGET_LOCATION,
    }));
  }
}

async function setScale(page: Page, percent: 50 | 100 | 150 | 200) {
  const label = page.locator(".pdf-toolbar-scale");
  while (Number((await label.textContent())?.replace("%", "")) < percent) {
    await page.getByRole("button", { name: "放大" }).click();
  }
  while (Number((await label.textContent())?.replace("%", "")) > percent) {
    await page.getByRole("button", { name: "缩小" }).click();
  }
  await expect(label).toHaveText(`${percent}%`);
}

async function setRotation(page: Page, rotation: 0 | 90 | 180 | 270) {
  const targetPage = page.getByTestId(`pdf-page-${TARGET_PAGE}`);
  while (Number(await targetPage.getAttribute("data-rotation")) !== rotation) {
    await page.getByRole("button", { name: "顺时针旋转" }).click();
  }
  await expect(targetPage).toHaveAttribute("data-rotation", String(rotation));
}

async function expectHighlightsAligned(page: Page) {
  const targetPage = page.getByTestId(`pdf-page-${TARGET_PAGE}`);
  const highlights = targetPage.getByTestId("pdf-citation-highlight");
  await expect.poll(async () => {
    if (await highlights.count() !== 2) return Number.POSITIVE_INFINITY;
    const lineBoxes = await targetPage.locator(".pdf-text-layer span").evaluateAll((spans, labels) =>
      (labels as string[]).map((label) => {
        const span = spans.find((candidate) => candidate.textContent === label);
        if (!span) return null;
        const rect = span.getBoundingClientRect();
        return { left: rect.left, top: rect.top, right: rect.right, bottom: rect.bottom };
      }), TARGET_LINES);
    if (lineBoxes.some((box) => box === null)) return Number.POSITIVE_INFINITY;

    let largestDelta = 0;
    for (let index = 0; index < lineBoxes.length; index += 1) {
      const highlight = await highlights.nth(index).boundingBox();
      if (!highlight) return Number.POSITIVE_INFINITY;
      const actual = {
        left: highlight.x,
        top: highlight.y,
        right: highlight.x + highlight.width,
        bottom: highlight.y + highlight.height,
      };
      for (const edge of ["left", "top", "right", "bottom"] as const) {
        largestDelta = Math.max(largestDelta, Math.abs(actual[edge] - lineBoxes[index]![edge]));
      }
    }
    return largestDelta;
  }, { message: "each highlight edge must stay within 3px of its PDF.js Text Layer line" }).toBeLessThanOrEqual(3);
}

test("CITE-E2E-001/002 jumps to the cited page and highlights only its two target lines", async ({ page }) => {
  await mockPaper(page, 4001, 5, true);

  await page.goto("/papers/4001?page=3&paragraphId=7001&citationId=6301");

  await expect(page.getByTestId("pdf-page-3")).toBeInViewport();
  await expect(page.getByTestId("pdf-page-3").getByTestId("pdf-citation-highlight")).toHaveCount(2);
  await expect(page.getByTestId("pdf-page-2").getByTestId("pdf-citation-highlight")).toHaveCount(0);
});

test("citation lines remain aligned within 3px through zoom, rotation, and scrolling", async ({ page }) => {
  await mockPaper(page, 4001, 5, true);
  await page.goto("/papers/4001?page=3&paragraphId=7001&citationId=6301");
  await expect(page.getByTestId("pdf-page-3")).toBeInViewport();

  for (const scale of [50, 100, 150, 200] as const) {
    await setScale(page, scale);
    for (const rotation of [0, 90, 180, 270] as const) {
      await setRotation(page, rotation);
      await page.getByTestId(`pdf-page-slot-${TARGET_PAGE}`).scrollIntoViewIfNeeded();
      await expect(page.getByTestId(`pdf-page-${TARGET_PAGE}`)).toBeInViewport();
      await expectHighlightsAligned(page);
    }
  }

  const targetSlot = page.getByTestId("pdf-page-slot-3");
  const heightBefore = await targetSlot.evaluate((element) => element.getBoundingClientRect().height);
  await page.getByTestId("pdf-page-slot-1").scrollIntoViewIfNeeded();
  await expect(page.getByTestId("pdf-page-3")).not.toBeInViewport();
  await targetSlot.scrollIntoViewIfNeeded();
  await expect(page.getByTestId("pdf-page-3")).toBeInViewport();
  await expectHighlightsAligned(page);
  expect(await targetSlot.evaluate((element) => element.getBoundingClientRect().height)).toBe(heightBefore);
});

test("a 100-page document keeps stable slots and heavy canvas pixels only near visible pages", async ({ page }) => {
  await mockPaper(page, 4100, 100, false);
  await page.goto("/papers/4100");
  await expect(page.getByTestId("pdf-page-slot-100")).toBeAttached();
  await expect(page.getByTestId(/pdf-page-slot-/)).toHaveCount(100);
  await expect.poll(() => page.getByTestId("pdf-page-1").getByTestId("pdf-page-canvas").evaluate(
    (canvas: HTMLCanvasElement) => canvas.width > 0 && canvas.height > 0,
  )).toBe(true);

  const middleSlot = page.getByTestId("pdf-page-slot-50");
  const heightBefore = await middleSlot.evaluate((element) => element.getBoundingClientRect().height);
  await middleSlot.scrollIntoViewIfNeeded();
  await expect(page.getByTestId("pdf-page-50")).toBeInViewport();
  await expect.poll(() => page.getByTestId("pdf-page-50").getByTestId("pdf-page-canvas").evaluate(
    (canvas: HTMLCanvasElement) => canvas.width > 0 && canvas.height > 0,
  )).toBe(true);
  await expect.poll(() => page.getByTestId("pdf-page-1").getByTestId("pdf-page-canvas").evaluate(
    (canvas: HTMLCanvasElement) => canvas.width === 0 && canvas.height === 0,
  )).toBe(true);

  await expect.poll(() => page.locator(".pdf-scroll-container").evaluate((container) => {
    const root = container.getBoundingClientRect();
    const visible = [...container.querySelectorAll<HTMLElement>(".pdf-page-slot")]
      .filter((slot) => {
        const rect = slot.getBoundingClientRect();
        return rect.bottom > root.top && rect.top < root.bottom && rect.right > root.left && rect.left < root.right;
      })
      .map((slot) => Number(slot.dataset.pageNumber));
    const allowed = new Set(visible.flatMap((pageNumber) => [pageNumber - 1, pageNumber, pageNumber + 1]));
    const canvases = [...container.querySelectorAll<HTMLCanvasElement>(".pdf-page-canvas")]
      .filter((canvas) => canvas.width > 0 && canvas.height > 0)
      .map((canvas) => Number(canvas.closest<HTMLElement>(".pdf-page-slot")?.dataset.pageNumber));
    return canvases.length > 0 && canvases.every((pageNumber) => allowed.has(pageNumber));
  })).toBe(true);
  expect(await middleSlot.evaluate((element) => element.getBoundingClientRect().height)).toBe(heightBefore);
});
