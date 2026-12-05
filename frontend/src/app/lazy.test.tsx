import { render, screen } from '@testing-library/react'
import { lazyComponent, lazyRoute } from './lazy'

function Page({ title = 'Loaded page' }: { title?: string }) {
  return <h1>{title}</h1>
}

describe('lazy loading', () => {
  it('renders a route element that loads its page on first render', async () => {
    let resolve: (page: typeof Page) => void = () => {}
    const element = lazyRoute(() => new Promise<typeof Page>((r) => (resolve = r)))

    render(element)

    expect(screen.getByRole('status', { name: 'Loading page' })).toBeInTheDocument()
    resolve(Page)
    expect(await screen.findByRole('heading', { name: 'Loaded page' })).toBeInTheDocument()
  })

  it('wraps a component so it can be rendered with props while it loads', async () => {
    const LazyPage = lazyComponent(async () => Page)

    render(<LazyPage title="With props" />)

    expect(await screen.findByRole('heading', { name: 'With props' })).toBeInTheDocument()
  })
})
