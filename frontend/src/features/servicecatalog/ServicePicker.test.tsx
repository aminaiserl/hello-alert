import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { useState } from 'react'
import { mockApi } from '@/test/mockApi'
import { renderWithProviders } from '@/test/render'
import { ServicePicker } from './index'
import { allServices, checkout, crawler } from './testData'

function Harness({ initial = null, disabled = false }: { initial?: string | null; disabled?: boolean }) {
  const [value, setValue] = useState<string | null>(initial)
  return (
    <div>
      <label htmlFor="service">Service</label>
      <ServicePicker id="service" value={value} onChange={setValue} disabled={disabled} />
      <output data-testid="value">{value ?? 'none'}</output>
    </div>
  )
}

describe('ServicePicker', () => {
  it('lists services with their team and selects one', async () => {
    mockApi({ 'GET /api/v1/services': { body: allServices } })
    renderWithProviders(<Harness />)

    await userEvent.click(screen.getByLabelText('Service'))
    const listbox = await screen.findByRole('listbox')
    expect(within(listbox).getAllByRole('option')).toHaveLength(3)
    expect(within(listbox).getByRole('option', { name: /Crawler.*Search/ })).toBeInTheDocument()

    await userEvent.click(within(listbox).getByRole('option', { name: /Crawler/ }))

    expect(screen.getByTestId('value')).toHaveTextContent(crawler.id)
    expect(screen.queryByRole('listbox')).not.toBeInTheDocument()
    expect(screen.getByLabelText('Service')).toHaveValue('Crawler')
    expect(screen.getByText('Owned by Search')).toBeInTheDocument()
  })

  it('filters by service or team name as the user types', async () => {
    mockApi({ 'GET /api/v1/services': { body: allServices } })
    renderWithProviders(<Harness />)

    await userEvent.type(screen.getByLabelText('Service'), 'pay')

    const options = within(await screen.findByRole('listbox')).getAllByRole('option')
    expect(options.map((o) => o.textContent)).toEqual([
      expect.stringContaining('Checkout API'),
      expect.stringContaining('Ledger'),
    ])
    await userEvent.type(screen.getByLabelText('Service'), 'zzz')
    expect(screen.getByText('No matching services')).toBeInTheDocument()
  })

  it('selects with the keyboard', async () => {
    mockApi({ 'GET /api/v1/services': { body: allServices } })
    renderWithProviders(<Harness />)

    await userEvent.type(screen.getByLabelText('Service'), 'l')
    await screen.findByRole('listbox')
    await userEvent.keyboard('{ArrowDown}{Enter}')

    // "l" matches Crawler and Ledger; ArrowDown moves from the first to the second.
    expect(screen.getByTestId('value')).toHaveTextContent('20000000-0000-0000-0000-000000000002')
  })

  it('shows the selected service and clears it', async () => {
    mockApi({ 'GET /api/v1/services': { body: allServices } })
    renderWithProviders(<Harness initial={checkout.id} />)

    expect(await screen.findByDisplayValue('Checkout API')).toBeInTheDocument()
    expect(screen.getByText('Owned by Payments')).toBeInTheDocument()

    await userEvent.click(screen.getByRole('button', { name: 'Clear service' }))

    expect(screen.getByTestId('value')).toHaveTextContent('none')
    expect(screen.getByLabelText('Service')).toHaveValue('')
  })

  it('can be disabled', async () => {
    mockApi({ 'GET /api/v1/services': { body: allServices } })
    renderWithProviders(<Harness initial={checkout.id} disabled />)

    expect(await screen.findByDisplayValue('Checkout API')).toBeDisabled()
    expect(screen.queryByRole('button', { name: 'Clear service' })).not.toBeInTheDocument()
  })

  it('reports when services cannot be loaded', async () => {
    mockApi({
      'GET /api/v1/services': {
        status: 500,
        body: { code: 'INTERNAL_ERROR', message: 'x', correlationId: 'c' },
      },
    })
    renderWithProviders(<Harness />)

    expect(await screen.findByText('Could not load services', {}, { timeout: 4000 })).toBeInTheDocument()
  })
})
