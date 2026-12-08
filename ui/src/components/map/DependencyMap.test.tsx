import { screen } from '@testing-library/react';
import { describe, expect, it, vi } from 'vitest';
import { examples } from '../../api/mock';
import { lastCy } from '../../test/cytoscapeHeadless';
import { renderWithProviders } from '../../test/render';
import { DependencyMap } from './DependencyMap';

describe('DependencyMap', () => {
  it('mock grafı çizer: döngüdeki iki servis birbirine bağlı', () => {
    renderWithProviders(<DependencyMap graph={examples.graph} />);

    expect(screen.getByRole('img', { name: /8 servis, 12 bağımlılık/ })).toBeInTheDocument();
    const cy = lastCy();
    expect(cy.nodes()).toHaveLength(8);
    expect(cy.edges()).toHaveLength(12);
    const account = cy.getElementById('account');
    expect(account.edgesWith(cy.getElementById('customer'))).toHaveLength(2);
  });

  it('düğüme tıklama olayını servis id ile dışarı verir', () => {
    const onNodeSelect = vi.fn();
    renderWithProviders(<DependencyMap graph={examples.graph} onNodeSelect={onNodeSelect} />);

    lastCy().getElementById('transfer').emit('tap');
    expect(onNodeSelect).toHaveBeenCalledWith('transfer');
  });

  it('bileşen kaldırılınca Cytoscape örneği yok edilir', () => {
    const { unmount } = renderWithProviders(<DependencyMap graph={examples.graph} />);
    const cy = lastCy();
    unmount();
    expect(cy.destroyed()).toBe(true);
  });
});
