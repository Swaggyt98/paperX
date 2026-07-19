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

export type PaperStatus = "PROCESSING" | "PARSED" | "FAILED";

export type Paper = {
  id: Id;
  originalFilename: string;
  status: PaperStatus;
  fileSize?: number;
  pageCount?: number;
  createdAt?: string;
  errorCode?: string;
  errorMessage?: string;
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
};

export type PaperUploadResponse = {
  paperId: Id;
  parseTaskId: Id;
  status: PaperStatus;
};

