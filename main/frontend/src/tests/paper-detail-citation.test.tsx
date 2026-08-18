// @vitest-environment jsdom

import { cleanup, render, waitFor } from "@testing-library/react";
import { afterEach, expect, it, vi } from "vitest";
import PaperDetailPage from "@/app/papers/[id]/page";
import { apiClient } from "@/lib/api";

let citationId = "6301";
const layoutProps = vi.hoisted(() => vi.fn());

vi.mock("next/navigation", () => ({
  useParams: () => ({ id: "4001" }),
  useRouter: () => ({ push: vi.fn(), replace: vi.fn() }),
    usePathname: () => "/papers/4001",
  useSearchParams: () => ({
    get: (key: string) => key === "citationId" ? citationId : key === "page" ? "3" : null,
  }),
}));

vi.mock("@/lib/auth", () => ({ hasAccessToken: () => true, AUTH_UNAUTHORIZED_EVENT: "auth:unauthorized" }));
vi.mock("@/components/paper/PaperReaderLayout", () => ({
  PaperReaderLayout: (props: unknown) => {
    layoutProps(props);
    return <div data-testid="paper-reader-layout" />;
  },
}));

function deferred<T>() {
  let resolve!: (value: T) => void;
  const promise = new Promise<T>((promiseResolve) => { resolve = promiseResolve; });
  return { promise, resolve };
}

afterEach(() => {
  cleanup();
  citationId = "6301";
  layoutProps.mockReset();
  vi.restoreAllMocks();
});

it("clears the previous citation location while a different citation loads", async () => {
  const secondCitation = deferred<never>();
  vi.spyOn(apiClient, "getPaperDetail").mockResolvedValue({
    paper: { id: 4001, originalFilename: "attention.pdf", status: "PARSED" },
    paragraphs: [],
    card: null,
  });
  vi.spyOn(apiClient, "getCitation")
    .mockResolvedValueOnce({
      citationId: 6301,
      quoteText: "first",
      paperId: 4001,
      paperTitle: "attention.pdf",
      paragraphId: 7001,
      pageNo: 3,
      location: {
        pageNo: 3,
        pageBox: [0, 0, 600, 840],
        pageWidth: 600,
        pageHeight: 840,
        sourceRotation: 0,
        lineRects: [[72, 700, 320, 716]],
      },
    })
    .mockReturnValueOnce(secondCitation.promise);

  const { rerender } = render(<PaperDetailPage />);
  await waitFor(() => expect(layoutProps).toHaveBeenLastCalledWith(expect.objectContaining({
    citationLocation: expect.objectContaining({ pageNo: 3 }),
  })));

  const callsBeforeSwitch = layoutProps.mock.calls.length;
  citationId = "6302";
  rerender(<PaperDetailPage />);

  expect(layoutProps.mock.calls[callsBeforeSwitch]?.[0]).toEqual(expect.objectContaining({ citationLocation: null }));
  await waitFor(() => expect(apiClient.getCitation).toHaveBeenCalledWith("6302"));
  expect(layoutProps).toHaveBeenLastCalledWith(expect.objectContaining({ citationLocation: null }));
});
