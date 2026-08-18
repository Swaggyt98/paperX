import { AUTH_UNAUTHORIZED_EVENT, clearAccessToken, getAccessToken, getRefreshToken, setAccessToken, setRefreshToken } from "@/lib/auth";
import { validatePdfFile } from "@/lib/upload-validation";
import type {
  AdminBuiltinKnowledgeBaseRequest,
  AdminBuiltinKnowledgeBaseResponse,
  AdminParseFailureListResponse,
  AdminUsageResponse,
  AdminUserListResponse,
  AdminUserSummary,
  Citation,
  CitationDetail,
  CitationKind,
  CreateCitationRequest,
  CreateKnowledgeBaseRequest,
  CreateQaSessionResponse,
  KnowledgeBaseCreateResponse,
  KnowledgeBaseListResponse,
  KnowledgeBaseStats,
  ListPaperFiguresResponse,
  ListPaperFormulasResponse,
  ListPaperTablesResponse,
  LoginRequest,
  LoginResponse,
  PaperDetailResponse,
  PaperListResponse,
  PaperTagsResponse,
  PaperTagCandidatesResponse,
  PaperUploadResponse,
  ParsedFigure,
  ParsedFormula,
  ParsedTable,
  QaAnswerResponse,
  QaSessionDetailResponse,
  QaSessionListResponse,
  SendQaMessageRequest,
  GraphApiEdge,
  GraphApiNode,
  GraphApiNodeDetail,
  Id,
} from "@/types";

const API_BASE_URL = process.env.NEXT_PUBLIC_API_BASE_URL ?? "/api/v1";
const BACKEND_URL = "http://127.0.0.1:8080/api/v1";
const TOKEN_REFRESH_SKEW_MS = 30_000;

export class ApiClientError extends Error {
  readonly status: number;
  readonly code: string;

  constructor(status: number, code: string, message: string) {
    super(message);
    this.name = "ApiClientError";
    this.status = status;
    this.code = code;
  }
}


async function fetchUploadFile<T>(path: string, form: FormData, retryOnUnauthorized = true): Promise<T> {
  const token = getAccessToken();
  if (token && retryOnUnauthorized && shouldRefreshBeforeRequest(token) && (await refreshAccessToken())) {
    return fetchUploadFile<T>(path, form, false);
  }
  const controller = new AbortController();
  const timeout = setTimeout(() => controller.abort(), 120_000);
  const headers = new Headers();
  if (token) headers.set("Authorization", "Bearer " + token);

  try {
    const response = await fetch(BACKEND_URL + path, {
      method: "POST",
      headers,
      body: form,
      signal: controller.signal,
    });

    if (!response.ok) {
      const error = await parseError(response);
      if (token && error.status === 401 && retryOnUnauthorized) {
        const currentToken = getAccessToken();
        if (currentToken && currentToken !== token) {
          return fetchUploadFile<T>(path, form, false);
        }
        if (currentToken === token && (await refreshAccessToken())) {
          return fetchUploadFile<T>(path, form, false);
        }
        if (getAccessToken() === token) {
          clearAccessToken();
          if (typeof window !== "undefined") {
            window.dispatchEvent(new Event(AUTH_UNAUTHORIZED_EVENT));
          }
        }
      }
      throw error;
    }

    try {
      return (await response.json()) as T;
    } catch {
      throw new ApiClientError(response.status, "UPLOAD_RESPONSE_INVALID", "Non-JSON response");
    }
  } catch (error) {
    if (error instanceof DOMException && error.name === "AbortError") {
      throw new ApiClientError(0, "UPLOAD_TIMEOUT", "Upload timed out");
    }
    throw error;
  } finally {
    clearTimeout(timeout);
  }
}

async function parseError(response: Response): Promise<ApiClientError> {
  try {
    const body = (await response.json()) as { code?: string; message?: string };
    const code = body.code ?? `HTTP_${response.status}`;
    return new ApiClientError(response.status, code, body.message ?? code);
  } catch {
    const code = `HTTP_${response.status}`;
    return new ApiClientError(response.status, code, code);
  }
}

async function refreshAccessToken(): Promise<boolean> {
  const refreshToken = getRefreshToken();
  if (!refreshToken) {
    return false;
  }

  const response = await fetch(`${API_BASE_URL}/auth/refresh`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ refreshToken }),
  });
  if (!response.ok) {
    return false;
  }

  const body = (await response.json()) as LoginResponse;
  setAccessToken(body.accessToken);
  setRefreshToken(body.refreshToken);
  return true;
}

function shouldRefreshBeforeRequest(token: string): boolean {
  try {
    const payload = token.split(".")[1];
    if (!payload) {
      return false;
    }
    const normalizedPayload = payload.replace(/-/g, "+").replace(/_/g, "/");
    const paddedPayload = normalizedPayload.padEnd(normalizedPayload.length + ((4 - (normalizedPayload.length % 4)) % 4), "=");
    const body = JSON.parse(atob(paddedPayload)) as { exp?: number };
    return typeof body.exp === "number" && body.exp * 1000 <= Date.now() + TOKEN_REFRESH_SKEW_MS;
  } catch {
    return false;
  }
}

async function requestJson<T>(path: string, init: RequestInit = {}, retryOnUnauthorized = true): Promise<T> {
  const token = getAccessToken();
  if (token && retryOnUnauthorized && path !== "/auth/login" && path !== "/auth/refresh" && shouldRefreshBeforeRequest(token) && (await refreshAccessToken())) {
    return requestJson<T>(path, init, false);
  }

  const headers = new Headers(init.headers);

  if (!(init.body instanceof FormData)) {
    headers.set("Content-Type", "application/json");
  }

  if (token) {
    headers.set("Authorization", `Bearer ${token}`);
  }

  const response = await fetch(`${API_BASE_URL}${path}`, {
    ...init,
    headers,
  });

  if (!response.ok) {
    const error = await parseError(response);
    if (token && error.status === 401) {
      const currentToken = getAccessToken();
      if (retryOnUnauthorized && path !== "/auth/login" && path !== "/auth/refresh") {
        if (currentToken && currentToken !== token) {
          return requestJson<T>(path, init, false);
        }
        if (currentToken === token && (await refreshAccessToken())) {
          return requestJson<T>(path, init, false);
        }
      }
      if (currentToken === token) {
        clearAccessToken();
        if (typeof window !== "undefined") {
          window.dispatchEvent(new Event(AUTH_UNAUTHORIZED_EVENT));
        }
      }
    }
    throw error;
  }

  return (await response.json()) as T;
}

export const apiClient = {
  login(request: LoginRequest): Promise<LoginResponse> {
    return requestJson<LoginResponse>("/auth/login", {
      method: "POST",
      body: JSON.stringify(request),
    });
  },

  listKnowledgeBases(): Promise<KnowledgeBaseListResponse> {
    return requestJson<KnowledgeBaseListResponse>("/knowledge-bases");
  },

  createKnowledgeBase(request: CreateKnowledgeBaseRequest): Promise<KnowledgeBaseCreateResponse> {
    return requestJson<KnowledgeBaseCreateResponse>("/knowledge-bases", {
      method: "POST",
      body: JSON.stringify(request),
    });
  },

  getKnowledgeBaseStats(kbId: Id): Promise<KnowledgeBaseStats> {
    return requestJson<KnowledgeBaseStats>(`/knowledge-bases/${kbId}/stats`);
  },

  listPapers(kbId: Id, tagFilters: string[] = []): Promise<PaperListResponse> {
    const query = tagFilters.length > 0 ? `?${tagFilters.map((tag) => `tags=${encodeURIComponent(tag)}`).join("&")}` : "";
    return requestJson<PaperListResponse>(`/knowledge-bases/${kbId}/papers${query}`);
  },

  getPaperPdfSource(paperId: Id) {
    const token = getAccessToken();
    return {
      url: `${API_BASE_URL}/papers/${paperId}/file`,
      httpHeaders: token ? { Authorization: `Bearer ${token}` } : {},
      withCredentials: false,
    };
  },

  getPaperDetail(paperId: Id): Promise<PaperDetailResponse> {
    return requestJson<PaperDetailResponse>(`/papers/${paperId}`);
  },

  

  getPaperRelationGraph(kbId: Id): Promise<{ nodes: GraphApiNode[]; edges: GraphApiEdge[]; generated: boolean }> {
    return requestJson(`/knowledge-bases/${kbId}/graphs/paper-relations`);
  },

  getTopicClusterGraph(kbId: Id): Promise<{ nodes: GraphApiNode[]; edges: GraphApiEdge[]; generated: boolean }> {
    return requestJson(`/knowledge-bases/${kbId}/graphs/topic-clusters`);
  },

  getMethodTaskDatasetGraph(kbId: Id): Promise<{ nodes: GraphApiNode[]; edges: GraphApiEdge[]; generated: boolean }> {
    return requestJson(`/knowledge-bases/${kbId}/graphs/method-task-dataset`);
  },

  getGraphNodeDetail(nodeId: number): Promise<GraphApiNodeDetail> {
    return requestJson<GraphApiNodeDetail>(`/graphs/nodes/${nodeId}`);
  },

  createQaSession(kbId: Id, title: string): Promise<CreateQaSessionResponse> {
    return requestJson<CreateQaSessionResponse>(`/knowledge-bases/${kbId}/qa/sessions`, {
      method: "POST",
      body: JSON.stringify({ title }),
    });
  },

  listQaSessions(kbId: Id): Promise<QaSessionListResponse> {
    return requestJson<QaSessionListResponse>(`/knowledge-bases/${kbId}/qa/sessions`);
  },

  getQaSession(sessionId: Id): Promise<QaSessionDetailResponse> {
    return requestJson<QaSessionDetailResponse>(`/qa/sessions/${sessionId}`);
  },

  sendQaMessage(sessionId: Id, request: SendQaMessageRequest): Promise<QaAnswerResponse> {
    return requestJson<QaAnswerResponse>(`/qa/sessions/${sessionId}/messages`, {
      method: "POST",
      body: JSON.stringify(request),
    });
  },

  getCitation(citationId: Id): Promise<CitationDetail> {
    return requestJson<CitationDetail>(`/citations/${citationId}`);
  },

  async uploadPaper(kbId: Id, file: File, copyrightConfirmed: boolean): Promise<PaperUploadResponse> {
    const validationError = validatePdfFile(file);
    if (validationError) {
      throw new ApiClientError(400, "PAPER_TYPE_INVALID", validationError);
    }

    if (!copyrightConfirmed) {
      throw new ApiClientError(400, "PAPER_COPYRIGHT_REQUIRED", "请先确认版权声明");
    }

    const form = new FormData();
    form.set("file", file);
    form.set("copyrightConfirmed", String(copyrightConfirmed));

    return fetchUploadFile<PaperUploadResponse>("/knowledge-bases/" + kbId + "/papers", form);



  },

  deleteKnowledgeBase(kbId: Id): Promise<void> {
    return requestJson<void>(`/knowledge-bases/${kbId}`, { method: "DELETE" });
  },

  deleteQaSession(sessionId: Id): Promise<void> {
    return requestJson<void>(`/qa/sessions/${sessionId}`, { method: "DELETE" });
  },

  deleteQaMessage(messageId: Id): Promise<void> {
    return requestJson<void>(`/qa/messages/${messageId}`, { method: "DELETE" });
  },

  listAdminUsers(params: { username?: string; status?: string; page?: number; size?: number } = {}): Promise<AdminUserListResponse> {
    const search = new URLSearchParams();
    if (params.username) search.set("username", params.username);
    if (params.status) search.set("status", params.status);
    if (params.page !== undefined) search.set("page", String(params.page));
    if (params.size !== undefined) search.set("size", String(params.size));
    const suffix = search.toString() ? `?${search.toString()}` : "";
    return requestJson<AdminUserListResponse>(`/admin/users${suffix}`);
  },

  updateAdminUserRoles(userId: Id, roles: string[]): Promise<AdminUserSummary> {
    return requestJson<AdminUserSummary>(`/admin/users/${userId}/roles`, {
      method: "PATCH",
      body: JSON.stringify({ roles }),
    });
  },

  updateAdminUserWhitelist(userId: Id, enabled: boolean, reason?: string): Promise<AdminUserSummary> {
    return requestJson<AdminUserSummary>(`/admin/users/${userId}/whitelist`, {
      method: "PATCH",
      body: JSON.stringify({ enabled, reason: reason ?? null }),
    });
  },

  getAdminUsage(from: string, to: string): Promise<AdminUsageResponse> {
    const search = new URLSearchParams({ from, to });
    return requestJson<AdminUsageResponse>(`/admin/usage?${search.toString()}`);
  },

  listAdminParseFailures(limit = 50): Promise<AdminParseFailureListResponse> {
    return requestJson<AdminParseFailureListResponse>(`/admin/parse-failures?limit=${limit}`);
  },

  createAdminBuiltinKnowledgeBase(request: AdminBuiltinKnowledgeBaseRequest): Promise<AdminBuiltinKnowledgeBaseResponse> {
    return requestJson<AdminBuiltinKnowledgeBaseResponse>(`/admin/builtin-knowledge-bases`, {
      method: "POST",
      body: JSON.stringify(request),
    });
  },
  listPaperTagCandidates(kbId: Id): Promise<PaperTagCandidatesResponse> {
    return requestJson<PaperTagCandidatesResponse>(`/knowledge-bases/${kbId}/papers/tags`);
  },

  updatePaperTags(paperId: Id, tags: string[]): Promise<PaperTagsResponse> {
    return requestJson<PaperTagsResponse>(`/papers/${paperId}/tags`, {
      method: "PATCH",
      body: JSON.stringify({ tags }),
    });
  },

  batchDeletePapers(paperIds: Id[]): Promise<{ deleted: number }> {
    return requestJson<{ deleted: number }>("/papers/batch-delete", {
      method: "POST",
      body: JSON.stringify({ paperIds }),
    });
  },





  async listPaperFigures(paperId: Id): Promise<ParsedFigure[]> {
    const response = await requestJson(`/papers/${paperId}/figures`);
    return response.list ?? [];
  },

  async listPaperTables(paperId: Id): Promise<ParsedTable[]> {
    const response = await requestJson(`/papers/${paperId}/tables`);
    return response.list ?? [];
  },

  async listPaperFormulas(paperId: Id): Promise<ParsedFormula[]> {
    const response = await requestJson(`/papers/${paperId}/formulas`);
    return response.list ?? [];
  },

  async createCitation(request: CreateCitationRequest): Promise<Citation> {
    throw new Error("not implemented");
  },
};