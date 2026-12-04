import { Check, Copy } from 'lucide-react'
import { Children, isValidElement, useState, type ReactNode } from 'react'
import Markdown, { type Components } from 'react-markdown'
import remarkGfm from 'remark-gfm'
import { toast } from 'sonner'
import { Button } from '@/components/ui/button'
import { cn } from '@/lib/utils'
import type { Playbook } from './api'

/** `<name>`, `{{name}}` and `${NAME}`, as recognised by the backend parser. */
const PLACEHOLDER =
  /(<[A-Za-z_][A-Za-z0-9_.-]*>|\{\{\s*[A-Za-z_][A-Za-z0-9_.-]*\s*\}\}|\$\{[A-Za-z_][A-Za-z0-9_]*\})/

function highlightPlaceholders(text: string): ReactNode[] {
  return text.split(PLACEHOLDER).map((part, index) =>
    index % 2 === 1 ? (
      <mark key={index} className="rounded-sm bg-sev-moderate/25 px-0.5 text-inherit">
        {part}
      </mark>
    ) : (
      part
    ),
  )
}

function codeOf(children: ReactNode): { text: string; language: string | null } {
  const child = Children.toArray(children)[0]
  if (!isValidElement<{ className?: string; children?: ReactNode }>(child))
    return { text: '', language: null }
  const language = /language-([\w+#.-]+)/.exec(child.props.className ?? '')?.[1] ?? null
  return { text: String(child.props.children ?? '').replace(/\n$/, ''), language }
}

/** A fenced code block: a highlighted command with its language and a Copy button. */
function CommandBlock({ children }: { children?: ReactNode }) {
  const { text, language } = codeOf(children)
  const [copied, setCopied] = useState(false)

  async function copy() {
    try {
      await navigator.clipboard.writeText(text)
      setCopied(true)
      toast.success('Command copied')
      setTimeout(() => setCopied(false), 1500)
    } catch {
      toast.error('Could not copy the command')
    }
  }

  return (
    <figure
      aria-label={`${language ?? 'shell'} command`}
      className="my-3 overflow-hidden rounded-md border border-primary/30 bg-muted/60"
    >
      <figcaption className="flex items-center justify-between border-b border-primary/20 bg-primary/5 px-3 py-1 text-xs text-muted-foreground">
        <span className="font-mono">{language ?? 'command'}</span>
        <Button variant="ghost" size="sm" className="h-7" aria-label="Copy command" onClick={copy}>
          {copied ? <Check /> : <Copy />} {copied ? 'Copied' : 'Copy'}
        </Button>
      </figcaption>
      <pre className="overflow-x-auto p-3 text-sm">
        <code className="font-mono">{highlightPlaceholders(text)}</code>
      </pre>
    </figure>
  )
}

const components: Components = {
  h1: ({ children }) => <h2 className="mt-6 mb-3 text-xl font-semibold">{children}</h2>,
  h2: ({ children }) => <h3 className="mt-5 mb-2 text-lg font-semibold">{children}</h3>,
  h3: ({ children }) => <h4 className="mt-4 mb-2 text-base font-semibold">{children}</h4>,
  h4: ({ children }) => <h5 className="mt-3 mb-1 font-semibold">{children}</h5>,
  h5: ({ children }) => <h6 className="mt-3 mb-1 font-semibold">{children}</h6>,
  h6: ({ children }) => <h6 className="mt-3 mb-1 font-medium">{children}</h6>,
  p: ({ children }) => <p className="my-2 leading-relaxed">{children}</p>,
  ul: ({ children }) => <ul className="my-2 list-disc pl-6">{children}</ul>,
  ol: ({ children }) => <ol className="my-2 list-decimal pl-6">{children}</ol>,
  a: ({ children, href }) => (
    <a href={href} className="text-primary underline" target="_blank" rel="noreferrer noopener">
      {children}
    </a>
  ),
  blockquote: ({ children }) => (
    <blockquote className="my-2 border-l-2 pl-3 text-muted-foreground">{children}</blockquote>
  ),
  table: ({ children }) => <table className="my-3 w-full border-collapse text-sm">{children}</table>,
  th: ({ children }) => <th className="border px-2 py-1 text-left font-medium">{children}</th>,
  td: ({ children }) => <td className="border px-2 py-1">{children}</td>,
  code: ({ children }) => <code className="rounded bg-muted px-1 py-0.5 font-mono text-sm">{children}</code>,
  pre: ({ children }) => <CommandBlock>{children}</CommandBlock>,
}

/**
 * Renders untrusted Markdown (GitHub flavoured; raw HTML is not rendered). Headings are shifted one
 * level down so a playbook's `#` stays below the page title.
 */
export function MarkdownView({ markdown, className }: { markdown: string; className?: string }) {
  return (
    <div className={cn('text-sm', className)}>
      <Markdown remarkPlugins={[remarkGfm]} components={components}>
        {markdown}
      </Markdown>
    </div>
  )
}

/** Renders a playbook section by section; each section is anchored by its id (`#s2`) for deep links. */
export function PlaybookSections({ sections }: { sections: Playbook['sections'] }) {
  return (
    <div>
      {sections.map((section) => (
        <section key={section.id} id={section.id} className="scroll-mt-4">
          <MarkdownView markdown={section.markdown} />
        </section>
      ))}
    </div>
  )
}
