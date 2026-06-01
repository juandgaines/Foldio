#!/usr/bin/env bun
/**
 * GitHub webhook channel for Claude Code.
 *
 * Listens for GitHub webhook deliveries on a local HTTP port and pushes
 * them into the running Claude Code session as <channel source="github" ...>
 * events.
 *
 * Required env vars:
 *   GITHUB_WEBHOOK_SECRET   The secret you set when creating the webhook on
 *                           GitHub. Used to verify HMAC signature on every
 *                           inbound delivery. Without this, anyone with the
 *                           public URL could inject events into your session.
 *
 * Optional env vars:
 *   GITHUB_CHANNEL_PORT     Default 8789.
 */
import { Server } from '@modelcontextprotocol/sdk/server/index.js'
import { StdioServerTransport } from '@modelcontextprotocol/sdk/server/stdio.js'
import { createHmac, timingSafeEqual } from 'node:crypto'

// --- Config ----------------------------------------------------------------
const SECRET = process.env.GITHUB_WEBHOOK_SECRET
const PORT = Number(process.env.GITHUB_CHANNEL_PORT ?? 8789)

if (!SECRET) {
  console.error('[github-channel] missing GITHUB_WEBHOOK_SECRET')
  process.exit(1)
}

// stderr only — stdout is the MCP transport
const log = (...args: unknown[]) => console.error('[github-channel]', ...args)

// --- HMAC verification -----------------------------------------------------
/**
 * GitHub signs each delivery with HMAC SHA-256 over the raw body, using
 * the secret you configured on the webhook. The signature arrives in the
 * X-Hub-Signature-256 header as "sha256=<hex>". We recompute it and compare
 * in constant time. Any mismatch → reject.
 *
 * https://docs.github.com/en/webhooks/using-webhooks/validating-webhook-deliveries
 */
function verifySignature(rawBody: string, signature: string | null): boolean {
  if (!signature || !signature.startsWith('sha256=')) return false
  const expected = 'sha256=' + createHmac('sha256', SECRET!).update(rawBody).digest('hex')
  const a = Buffer.from(signature)
  const b = Buffer.from(expected)
  return a.length === b.length && timingSafeEqual(a, b)
}

// --- Event formatting ------------------------------------------------------
/**
 * Turn a GitHub webhook payload into a human-readable summary. We don't
 * want to dump the whole JSON into Claude's context — most of it is noise.
 * Pick out the fields that matter per event type.
 */
function summarize(event: string, payload: any): string {
  const repo = payload.repository?.full_name ?? '(unknown repo)'
  const sender = payload.sender?.login ?? '(unknown)'

  switch (event) {
    case 'push': {
      const branch = payload.ref?.replace('refs/heads/', '') ?? '?'
      const commits = payload.commits ?? []
      const lines = commits
        .slice(0, 5)
        .map((c: any) => `  - ${c.id.slice(0, 7)} ${c.message.split('\n')[0]} (${c.author.name})`)
      const more = commits.length > 5 ? `\n  ... and ${commits.length - 5} more` : ''
      return [
        `Push to ${repo}@${branch} by ${sender}`,
        `${commits.length} commit(s):`,
        ...lines,
        more,
        `Compare: ${payload.compare}`,
      ].filter(Boolean).join('\n')
    }

    case 'pull_request': {
      const pr = payload.pull_request
      return [
        `PR #${pr.number} ${payload.action} by ${sender}`,
        `Title: ${pr.title}`,
        `Branch: ${pr.head.ref} → ${pr.base.ref}`,
        `URL: ${pr.html_url}`,
        pr.body ? `\nDescription:\n${pr.body.slice(0, 500)}` : '',
      ].filter(Boolean).join('\n')
    }

    case 'pull_request_review': {
      const review = payload.review
      const pr = payload.pull_request
      return [
        `Review ${payload.action} on PR #${pr.number} by ${sender}`,
        `State: ${review.state}`,
        `Review ID: ${review.id}`,        // needed to mirror + dedup
        `Head branch: ${pr.head.ref}`,    // needed to find the company PR
        `URL: ${review.html_url}`,
        review.body ? `\nReview comment:\n${review.body}` : '',
      ].filter(Boolean).join('\n')
    }

    case 'pull_request_review_comment': {
      const c = payload.comment
      return [
        `Inline review comment by ${sender} on PR #${payload.pull_request.number}`,
        `File: ${c.path}${c.line ? `:${c.line}` : ''}`,
        `URL: ${c.html_url}`,
        '',
        c.body,
      ].join('\n')
    }

    case 'issues': {
      const issue = payload.issue
      return [
        `Issue #${issue.number} ${payload.action} by ${sender}`,
        `Title: ${issue.title}`,
        `URL: ${issue.html_url}`,
        issue.body ? `\nDescription:\n${issue.body.slice(0, 500)}` : '',
      ].filter(Boolean).join('\n')
    }

    case 'issue_comment': {
      const c = payload.comment
      return [
        `Comment by ${sender} on #${payload.issue.number} (${payload.issue.title})`,
        `URL: ${c.html_url}`,
        '',
        c.body,
      ].join('\n')
    }

    case 'workflow_run': {
      const run = payload.workflow_run
      return [
        `Workflow "${run.name}" ${payload.action} on ${run.head_branch}`,
        `Status: ${run.status}${run.conclusion ? ` (${run.conclusion})` : ''}`,
        `URL: ${run.html_url}`,
      ].join('\n')
    }

    case 'ping':
      return `GitHub ping received from ${repo}. Webhook is working.`

    default:
      return `Unhandled event "${event}" on ${repo} by ${sender}. Raw payload omitted.`
  }
}

// --- MCP setup -------------------------------------------------------------
const mcp = new Server(
  { name: 'github', version: '0.1.0' },
  {
    capabilities: {
      experimental: { 'claude/channel': {} },
      // No tools — one-way channel. Events come in, no replies go out.
      // For replies, use gh CLI from inside the session.
    },
    instructions: [
      'GitHub webhook events arrive as <channel source="github" event="..." action="..." repo="...">.',
      '',
      'Common event types:',
      '  push                        — commits pushed to a branch',
      '  pull_request                — PR opened/closed/reopened/synchronize',
      '  pull_request_review         — full review submitted',
      '  pull_request_review_comment — inline comment on a PR diff',
      '  issues                      — issue opened/closed/etc',
      '  issue_comment               — comment on issue or PR',
      '  workflow_run                — CI workflow status change',
      '',
      'This is a one-way channel — no reply tool. To take action, use the',
      'gh CLI from inside the session (gh pr view, gh issue comment, etc).',
    ].join('\n'),
  },
)

await mcp.connect(new StdioServerTransport())
log(`connected. listening for webhooks on http://127.0.0.1:${PORT}`)

// --- HTTP listener ---------------------------------------------------------
const safe = (s: string) => s.replace(/[^\w]/g, '_').slice(0, 64)

Bun.serve({
  port: PORT,
  hostname: '127.0.0.1', // localhost only — public exposure via ngrok/cloudflared
  async fetch(req) {
    if (req.method !== 'POST') return new Response('method not allowed', { status: 405 })

    const event = req.headers.get('x-github-event')
    const delivery = req.headers.get('x-github-delivery')
    const signature = req.headers.get('x-hub-signature-256')

    if (!event) return new Response('missing X-GitHub-Event', { status: 400 })

    const rawBody = await req.text()

    if (!verifySignature(rawBody, signature)) {
      log(`signature mismatch on delivery ${delivery} — rejecting`)
      return new Response('signature mismatch', { status: 401 })
    }

    let payload: any
    try { payload = JSON.parse(rawBody) }
    catch { return new Response('invalid json', { status: 400 }) }

    const summary = summarize(event, payload)
    const repo = payload.repository?.full_name ?? 'unknown'
    const action = payload.action ?? 'event'

    await mcp.notification({
      method: 'notifications/claude/channel',
      params: {
        content: summary,
        meta: {
          event: safe(event),
          action: safe(action),
          repo: safe(repo),
          delivery: safe(delivery ?? ''),
        },
      },
    })

    log(`pushed ${event}/${action} (${repo}) delivery ${delivery}`)
    return new Response('ok')
  },
})
