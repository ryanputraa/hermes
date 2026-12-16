import type { Inbox, InboxRequest, SignatureScheme } from './types'

export interface InboxForm {
  name: string
  slug: string
  signatureScheme: SignatureScheme
  signatureSecret: string
  clearSecret: boolean
  signatureHeader: string
  forwardUrl: string
  forwardEnabled: boolean
  maxRequests: number
  responseStatus: number
  responseContentType: string
  responseBody: string
}

export function emptyForm(): InboxForm {
  return {
    name: '',
    slug: '',
    signatureScheme: 'NONE',
    signatureSecret: '',
    clearSecret: false,
    signatureHeader: '',
    forwardUrl: '',
    forwardEnabled: false,
    maxRequests: 500,
    responseStatus: 200,
    responseContentType: 'application/json',
    responseBody: '{"ok":true}',
  }
}

export function formFrom(inbox: Inbox): InboxForm {
  return {
    name: inbox.name,
    slug: inbox.slug,
    signatureScheme: inbox.signatureScheme,
    signatureSecret: '',
    clearSecret: false,
    signatureHeader: inbox.signatureHeader ?? '',
    forwardUrl: inbox.forwardUrl ?? '',
    forwardEnabled: inbox.forwardEnabled,
    maxRequests: inbox.maxRequests,
    responseStatus: inbox.responseStatus,
    responseContentType: inbox.responseContentType,
    responseBody: inbox.responseBody,
  }
}

/**
 * The API body for a form. The secret is never sent back by the server, so an empty field means "keep the
 * saved one" when editing; clearing it is a separate, explicit choice.
 */
export function toRequest(form: InboxForm, editing: boolean): InboxRequest {
  const body: InboxRequest = {
    name: form.name.trim(),
    signatureScheme: form.signatureScheme,
    signatureHeader: form.signatureScheme === 'HMAC' ? form.signatureHeader.trim() : '',
    forwardUrl: form.forwardUrl.trim(),
    forwardEnabled: form.forwardEnabled && form.forwardUrl.trim() !== '',
    maxRequests: form.maxRequests,
    responseStatus: form.responseStatus,
    responseContentType: form.responseContentType.trim(),
    responseBody: form.responseBody,
  }
  if (!editing && form.slug.trim()) body.slug = form.slug.trim()
  if (form.signatureScheme === 'NONE' || form.clearSecret) body.signatureSecret = ''
  else if (form.signatureSecret) body.signatureSecret = form.signatureSecret
  return body
}

/** Checks the browser can make before a round trip; the server checks everything again. */
export function validate(form: InboxForm, secretSaved: boolean): Record<string, string> {
  const errors: Record<string, string> = {}
  if (!form.name.trim()) errors.name = 'Give the inbox a name'
  if (form.slug.trim() && !/^[a-z0-9][a-z0-9-]{2,39}$/.test(form.slug.trim())) {
    errors.slug = '3 to 40 lowercase letters, digits or dashes'
  }
  if (form.signatureScheme !== 'NONE' && !form.signatureSecret && (!secretSaved || form.clearSecret)) {
    errors.signatureSecret = 'Needed to check signatures'
  }
  if (form.signatureScheme === 'HMAC' && !form.signatureHeader.trim()) {
    errors.signatureHeader = 'Name the header that carries the signature'
  }
  const url = form.forwardUrl.trim()
  if (url && !/^https?:\/\/[^\s/?#]+/i.test(url)) errors.forwardUrl = 'Must be an http or https URL'
  if (form.forwardEnabled && !url) errors.forwardUrl = 'Set a URL to forward to'
  if (!Number.isInteger(form.maxRequests) || form.maxRequests < 1 || form.maxRequests > 10000) {
    errors.maxRequests = 'Between 1 and 10,000'
  }
  if (!Number.isInteger(form.responseStatus) || form.responseStatus < 200 || form.responseStatus > 599) {
    errors.responseStatus = 'A status from 200 to 599'
  }
  return errors
}

export const schemeHelp: Record<SignatureScheme, string> = {
  NONE: 'Store everything without checking who sent it.',
  GITHUB: 'Checks X-Hub-Signature-256. Use the secret from the webhook settings on GitHub.',
  STRIPE: 'Checks Stripe-Signature and its timestamp (5 minutes). Use the endpoint signing secret, whsec_…',
  STANDARD: 'Checks webhook-id, webhook-timestamp and webhook-signature, as Svix, Resend, Clerk and others send them. Use the whsec_… secret.',
  HMAC: 'HMAC-SHA256 of the body in a header you name, as hex or base64, with or without sha256=.',
}
