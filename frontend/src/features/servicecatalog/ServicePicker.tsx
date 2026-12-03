import { X } from 'lucide-react'
import { useId, useMemo, useState, type KeyboardEvent } from 'react'
import { Input } from '@/components/ui/input'
import { cn } from '@/lib/utils'
import { useServices } from './api'

export interface ServicePickerProps {
  /** The selected service id, or null when none is selected. */
  value: string | null
  onChange: (serviceId: string | null) => void
  /** Id of the text input, so a `<label htmlFor>` can point at it. */
  id?: string
  disabled?: boolean
  placeholder?: string
}

/** Searchable select over all active services (GET /api/v1/services), showing each service's owning team. */
export function ServicePicker({
  value,
  onChange,
  id,
  disabled = false,
  placeholder = 'Search services…',
}: ServicePickerProps) {
  const generatedId = useId()
  const inputId = id ?? generatedId
  const listboxId = `${inputId}-listbox`
  const { data: services = [], isError } = useServices()
  const selected = services.find((s) => s.id === value) ?? null

  const [open, setOpen] = useState(false)
  const [search, setSearch] = useState('')
  const [activeIndex, setActiveIndex] = useState(0)

  const matches = useMemo(() => {
    const needle = search.trim().toLowerCase()
    if (!needle) return services
    return services.filter(
      (s) => s.name.toLowerCase().includes(needle) || s.teamName.toLowerCase().includes(needle),
    )
  }, [services, search])

  function openWith(text: string) {
    setSearch(text)
    setActiveIndex(0)
    setOpen(true)
  }

  function choose(serviceId: string) {
    onChange(serviceId)
    setOpen(false)
    setSearch('')
  }

  function onKeyDown(event: KeyboardEvent<HTMLInputElement>) {
    if (event.key === 'ArrowDown' || event.key === 'ArrowUp') {
      event.preventDefault()
      if (!open) return openWith('')
      const step = event.key === 'ArrowDown' ? 1 : -1
      setActiveIndex((index) => (matches.length ? (index + step + matches.length) % matches.length : 0))
    } else if (event.key === 'Enter' && open) {
      event.preventDefault()
      const match = matches[activeIndex]
      if (match) choose(match.id)
    } else if (event.key === 'Escape') {
      setOpen(false)
    }
  }

  const activeOption = open ? matches[activeIndex] : undefined

  return (
    <div className="relative w-full">
      <div className="relative">
        <Input
          id={inputId}
          role="combobox"
          aria-expanded={open}
          aria-controls={listboxId}
          aria-autocomplete="list"
          aria-activedescendant={activeOption ? `${listboxId}-${activeOption.id}` : undefined}
          autoComplete="off"
          disabled={disabled}
          placeholder={placeholder}
          value={open ? search : (selected?.name ?? '')}
          onFocus={() => openWith('')}
          onClick={() => !open && openWith('')}
          onChange={(event) => openWith(event.target.value)}
          onBlur={() => setOpen(false)}
          onKeyDown={onKeyDown}
          className={cn(selected && !disabled && 'pr-8')}
        />
        {selected && !disabled && (
          <button
            type="button"
            aria-label="Clear service"
            className="absolute top-1/2 right-2 -translate-y-1/2 rounded-sm text-muted-foreground hover:text-foreground"
            onMouseDown={(event) => event.preventDefault()}
            onClick={() => {
              onChange(null)
              setSearch('')
            }}
          >
            <X className="size-4" />
          </button>
        )}
      </div>
      {selected && !open && (
        <p className="mt-1 text-xs text-muted-foreground">Owned by {selected.teamName}</p>
      )}
      {isError && <p className="mt-1 text-xs text-destructive">Could not load services</p>}
      {open && (
        <ul
          id={listboxId}
          role="listbox"
          className="absolute z-50 mt-1 max-h-64 w-full overflow-auto rounded-md border bg-popover p-1 text-popover-foreground shadow-md"
        >
          {matches.length === 0 && (
            <li className="px-2 py-1.5 text-sm text-muted-foreground">No matching services</li>
          )}
          {matches.map((service, index) => (
            <li
              key={service.id}
              id={`${listboxId}-${service.id}`}
              role="option"
              aria-selected={service.id === value}
              className={cn(
                'flex cursor-pointer items-center justify-between gap-2 rounded-sm px-2 py-1.5 text-sm',
                index === activeIndex && 'bg-accent text-accent-foreground',
              )}
              onMouseDown={(event) => event.preventDefault()}
              onMouseEnter={() => setActiveIndex(index)}
              onClick={() => choose(service.id)}
            >
              <span className="truncate">{service.name}</span>
              <span className="shrink-0 text-xs text-muted-foreground">{service.teamName}</span>
            </li>
          ))}
        </ul>
      )}
    </div>
  )
}
