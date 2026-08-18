export type Id = string | number;

export type UserProfile = {
  id: Id;
  username: string;
  roles: string[];
  paidEnabled: boolean;
};

export type LoginRequest = {
  username: string;
  password: string;
};

export type LoginResponse = {
  accessToken: string;
  refreshToken: string;
  userProfile: UserProfile;
};

export type ApiErrorBody = {
  code: string;
  message?: string;
};

export type KnowledgeBase = {
  id: Id;
  ownerId: Id;
  name: string;
  researchArea: string;
  description: string;
  tags: string[];
  visibility: string;
  domain: string;
};

export type CreateKnowledgeBaseRequest = {
  name: string;
  researchArea: string;
  description: string;
  tags: string[];
  visibility: string;
  domain: string;
};

export type KnowledgeBaseCreateResponse = {
  knowledgeBase: KnowledgeBase;
};

export type KnowledgeBaseListResponse = {
  list: KnowledgeBase[];
  total: number;
};

export type KnowledgeBaseStats = {
  papersTotal: number;
  papersParsed: number;
  papersParsing: number;
  papersFailed: number;
  parseSuccessRate: number;
  qaSessionsTotal: number;
  retrievalHits7d: number;
  citationHitRate7d: number;
};
export type GraphApiNode = {
  id: number;
  kbId: number;
  nodeType: string;
  label: string;
  paperId?: number | null;
  propertiesJson?: string | null;
};

export type GraphApiEdge = {
  id: number;
  kbId: number;
  sourceId: number;
  targetId: number;
  edgeType: string;
  evidenceParagraphId?: number | null;
  weight: number;
};

export type GraphApiRelatedPaper = {
  paperId: number;
  label: string;
  edgeType: string;
  weight: number;
};

export type GraphApiRelatedParagraph = {
  paragraphId: number;
  paperId: number;
  pageNo: number | null;
  quote: string;
  edgeType: string;
};

export type GraphApiNodeDetail = {
  id: number;
  kbId: number;
  nodeType: string;
  label: string;
  paperId: number | null;
  propertiesJson: string | null;
  relatedPapers: GraphApiRelatedPaper[];
  relatedParagraphs: GraphApiRelatedParagraph[];
};

export type PaperStatus = "PROCESSING" | "PARSED" | "FAILED";

export type Paper = {
  id: Id;
  knowledgeBaseId?: Id;
  originalFilename: string;
  status: PaperStatus;
  fileSize?: number;
  pageCount?: number;
  createdAt?: string;
  errorCode?: string;
  errorMessage?: string;
  tags?: string[];
};

export type PaperParagraph = {
  id: Id;
  pageNo: number;
  paragraphIndex: number;
  text: string;
};

export type PaperListResponse = {
  list: Paper[];
  total: number;
};

export type PaperDetailResponse = {
  paper: Paper;
  paragraphs: PaperParagraph[];
  card: PaperStructuredCard | null;
};

export type PaperStructuredCard = {
  paperId: Id;
  researchProblem: string | null;
  method: string | null;
  experimentSetup: string | null;
  datasets: string | null;
  baselines: string | null;
  results: string | null;
  conclusions: string | null;
  limitations: string | null;
  recommendedQuestions: string | null;
  status: "PENDING" | "SUCCEEDED" | "FAILED";
  errorCode: string | null;
  errorMessage: string | null;
  generatedAt: string | null;
};

export type PaperUploadResponse = {
  paperId: Id;
  parseTaskId: Id;
  status: PaperStatus;
};

export type AnswerMode =
  | "concise"
  | "detailed"
  | "academic"
  | "table_compare"
  | "review"
  | "experiment_design"
  | "evidence_only";

export type EvidenceLevel = "HIGH" | "MEDIUM" | "LOW";
export type QaAnswerStatus = "ANSWERED" | "REFUSED";
export type QaMessageStatus = "SUCCEEDED" | "REFUSED" | "FAILED";
export type QaMessageRole = "USER" | "ASSISTANT";

export type QaCitation = {
  citationId: Id;
  label: string;
  paperId: Id;
  paperTitle: string;
  paragraphId: Id;
  pageNo: number;
  quoteText: string;
  supportClaim: string;
};

export type QaRetrievedPaper = {
  paperId: Id;
  paperTitle: string;
  score: number;
};

export type QaSession = {
  sessionId: Id;
  knowledgeBaseId: Id;
  title: string;
  createdAt: string;
  updatedAt: string;
};

export type QaMessage = {
  messageId: Id;
  role: QaMessageRole;
  content: string;
  answerMode: AnswerMode | null;
  evidenceLevel: EvidenceLevel | null;
  status: QaMessageStatus;
  errorCode?: string | null;
  uncertainty: string | null;
  missingEvidence: string[];
  suggestedPaperDirections: string[];
  createdAt: string;
  citations: QaCitation[];
};

export type CreateQaSessionResponse = { sessionId: Id };
export type QaSessionListResponse = { list: QaSession[]; total: number };
export type QaSessionDetailResponse = { session: QaSession; messages: QaMessage[] };
export type SendQaMessageRequest = { question: string; answerMode: AnswerMode };

export type QaAnswerResponse = {
  messageId: Id;
  status: QaAnswerStatus;
  answer: string;
  citations: QaCitation[];
  evidenceLevel: EvidenceLevel | null;
  retrievedPapers: QaRetrievedPaper[];
  uncertainty: string | null;
  errorCode?: string | null;
  missingEvidence: string[];
  suggestedPaperDirections: string[];
};

export type CitationDetail = {
  citationId: Id;
  quoteText: string;
  paperId: Id;
  paperTitle: string;
  paragraphId: Id;
  pageNo: number;
  location: PdfLocation | null;
};

export type PdfLocation = {
  pageNo: number;
  pageBox: [number, number, number, number];
  pageWidth: number;
  pageHeight: number;
  sourceRotation: 0 | 90 | 180 | 270;
  lineRects: number[][];
};

export type CitationKind = "PARAGRAPH" | "TABLE" | "FIGURE" | "FORMULA";
export const CITATION_KIND_DEFAULT: CitationKind = "PARAGRAPH";

export type ParserUsed = "DOCLING" | "PYMUPDF" | "PDFPLUMBER" | "SCANNED";

export interface ParsedFigure {
  figureNo: number;
  caption: string;
  pageNo: number;
  bbox: [number, number, number, number];
}

export interface ParsedTable {
  tableNo: number;
  caption: string;
  pageNo: number;
  bbox: [number, number, number, number];
  rows: string[][];
}

export interface ParsedFormula {
  formulaNo: number;
  pageNo: number;
  bbox: [number, number, number, number];
  latex: string | null;
  displayMode: "display" | "inline";
}

export interface Citation {
  id: Id;
  paragraphId?: Id | null;
  pageNo: number;
  bbox: [number, number, number, number];
  kind: CitationKind;
  targetNo?: number | null;
  caption?: string | null;
}

export interface ListPaperFiguresResponse {
  list: ParsedFigure[];
  total: number;
}
export interface ListPaperTablesResponse {
  list: ParsedTable[];
  total: number;
}
export interface ListPaperFormulasResponse {
  list: ParsedFormula[];
  total: number;
}
export interface CreateCitationRequest {
  paperId: Id;
  qaMessageId: Id;
  kind: CitationKind;
  targetNo?: number | null;
  caption?: string | null;
  pageNo: number;
  bbox: [number, number, number, number];
  snippet: string;
}


export type AdminUserSummary = {
  id: Id;
  username: string;
  status: string;
  paidEnabled: boolean;
  whitelistEnabled: boolean;
  whitelistReason: string | null;
  whitelistedAt: string | null;
  roles: string[];
  createdAt: string;
};

export type AdminUserListResponse = {
  list: AdminUserSummary[];
  total: number;
};

export type AdminUsageResponse = {
  from: string;
  to: string;
  uploadCount: number;
  parseCount: number;
  qaCount: number;
};

export type AdminParseFailure = {
  paperId: Id;
  originalFilename: string;
  knowledgeBaseId: Id;
  ownerUsername: string;
  errorCode: string;
  errorMessage: string;
  startedAt: string | null;
  finishedAt: string | null;
};

export type AdminParseFailureListResponse = {
  list: AdminParseFailure[];
  total: number;
};

export type AdminBuiltinKnowledgeBaseRequest = {
  name: string;
  researchArea: string;
  description: string;
  tags: string[];
  domain: string;
};

export type AdminBuiltinKnowledgeBaseResponse = {
  id: Id;
  name: string;
  researchArea: string;
  description: string;
  tags: string[];
  domain: string;
  isBuiltin: boolean;
};
export type PaperTagCandidatesResponse = {
  tags: string[];
};
export type PaperTagsResponse = {
  paper: Paper;
  candidates: string[];
};
