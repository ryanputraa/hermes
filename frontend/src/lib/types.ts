export type SignatureScheme = 'NONE' | 'GITHUB' | 'STRIPE' | 'STANDARD' | 'HMAC'
export type SignatureStatus = 'UNCHECKED' | 'VALID' | 'INVALID' | 'MISSING'
export type DeliveryKind = 'FORWARD' | 'REPLAY'

export interface Inbox {
  id: number
  slug: string
  name: string
  createdAt: string
  responseStatus: number
  responseContentType: string
  responseBody: string
  forwardUrl: string | null
  forwardEnabled: boolean
  maxRequests: number
  signatureScheme: SignatureScheme
  signatureSecretSet: boolean
  signatureHeader: string | null
  requestCount: number
}

/** Body of create and update calls. Fields left out keep their value; "" clears the secret. */
export interface InboxRequest {
  name: string
  slug?: string
  responseStatus?: number
  responseContentType?: string
  responseBody?: string
  forwardUrl?: string
  forwardEnabled?: boolean
  maxRequests?: number
  signatureScheme?: SignatureScheme
  signatureSecret?: string
  signatureHeader?: string
}

export interface ForwardStatus {
  state: 'sending' | 'ok' | 'failed'
  kind: DeliveryKind | null
  tries: number
  statusCode: number | null
  error: string | null
}

export interface RequestSummary {
  id: number
  inboxId: number
  method: string
  path: string
  query: string | null
  contentType: string | null
  bodySize: number
  truncated: boolean
  remoteAddr: string | null
  receivedAt: string
  signatureStatus: SignatureStatus
  forward: ForwardStatus | null
}

export interface Header {
  name: string
  value: string
}

export interface Body {
  encoding: 'utf8' | 'base64'
  content: string
}

export interface Delivery {
  id: number
  requestId: number
  kind: DeliveryKind
  target: string
  attempt: number
  statusCode: number | null
  error: string | null
  durationMs: number
  responseSnippet: string | null
  deliveredAt: string
  ok: boolean
}

export interface RequestDetail {
  id: number
  inboxId: number
  inboxSlug: string
  method: string
  path: string
  query: string | null
  headers: Header[]
  contentType: string | null
  body: Body
  bodySize: number
  truncated: boolean
  remoteAddr: string | null
  receivedAt: string
  signatureStatus: SignatureStatus
  signatureDetail: string | null
  deliveries: Delivery[]
}
