import { screen } from '@testing-library/react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { examples } from '../../api/mock';
import type { GraphResponse } from '../../api/types';
import { lastCy } from '../../test/cytoscapeHeadless';
import { notificationImpact } from '../../test/fixtures';
import { renderWithProviders } from '../../test/render';
import { DependencyMap } from './DependencyMap';

const IMPACT_CLASSES = ['impact-changed', 'impact-direct', 'impact-indirect', 'impact-potential', 'impact-none'];

function impactClassOf(id: string): string | undefined {
  const el = lastCy().getElementById(id);
  return IMPACT_CLASSES.find((c) => el.hasClass(c));
}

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

  it('boş alana tıklama seçimi temizleme olayını verir, düğüme tıklama vermez', () => {
    const onBackgroundSelect = vi.fn();
    renderWithProviders(<DependencyMap graph={examples.graph} onBackgroundSelect={onBackgroundSelect} />);

    lastCy().getElementById('transfer').emit('tap');
    expect(onBackgroundSelect).not.toHaveBeenCalled();
    lastCy().emit('tap');
    expect(onBackgroundSelect).toHaveBeenCalledTimes(1);
  });

  it('bileşen kaldırılınca Cytoscape örneği yok edilir', () => {
    const { unmount } = renderWithProviders(<DependencyMap graph={examples.graph} />);
    const cy = lastCy();
    unmount();
    expect(cy.destroyed()).toBe(true);
  });

  describe('iki mod', () => {
    it('seçim yokken risk modu: hiçbir elemanda etki sınıfı yok', () => {
      renderWithProviders(<DependencyMap graph={examples.graph} />);
      expect(lastCy().elements(IMPACT_CLASSES.map((c) => `.${c}`).join(','))).toHaveLength(0);
    });

    it('account etkisi verilince etki sınıfları uygulanır, harita yeniden kurulmaz', () => {
      const { rerender } = renderWithProviders(<DependencyMap graph={examples.graph} />);
      const cy = lastCy();
      rerender(<DependencyMap graph={examples.graph} impact={examples.impact} />);

      // Nesnenin kendisi karşılaştırılmaz: başarısızlıkta Cytoscape örneğinin dökümü belleği taşırır.
    expect(lastCy() === cy).toBe(true);
      expect(impactClassOf('account')).toBe('impact-changed');
      for (const id of ['channel-api', 'customer', 'transfer']) expect(impactClassOf(id)).toBe('impact-direct');
      for (const id of ['fraud', 'ledger', 'notification']) expect(impactClassOf(id)).toBe('impact-indirect');
      expect(impactClassOf('core-banking')).toBe('impact-none');
      expect(cy.nodes('.impact-direct, .impact-indirect, .impact-potential')).toHaveLength(6);
      expect(cy.getElementById('ledger->transfer').hasClass('impact-path')).toBe(true);
      expect(impactClassOf('ledger->core-banking')).toBe('impact-none');
    });

    it('notification etkisinde etkilenenler potansiyel sınıfında', () => {
      renderWithProviders(<DependencyMap graph={examples.graph} impact={notificationImpact} />);

      for (const id of ['transfer', 'channel-api', 'ledger']) expect(impactClassOf(id)).toBe('impact-potential');
      expect(lastCy().nodes('.impact-direct, .impact-indirect')).toHaveLength(0);
    });

    it('seçim kalkınca risk moduna döner', () => {
      const { rerender } = renderWithProviders(<DependencyMap graph={examples.graph} impact={examples.impact} />);
      rerender(<DependencyMap graph={examples.graph} impact={null} />);

      expect(lastCy().elements(IMPACT_CLASSES.map((c) => `.${c}`).join(','))).toHaveLength(0);
      expect(lastCy().edges('.impact-path')).toHaveLength(0);
    });
  });

  describe('ekip vurgusu', () => {
    const hesap = new Set(['account', 'core-banking', 'ledger']);

    it('ekip servisleri team-member, diğer düğümler team-none sınıfı alır; etki sınıfı yoktur', () => {
      renderWithProviders(<DependencyMap graph={examples.graph} teamServices={hesap} />);
      const cy = lastCy();

      expect(cy.nodes('.team-member').map((n) => n.id()).sort()).toEqual(['account', 'core-banking', 'ledger']);
      expect(cy.nodes('.team-none')).toHaveLength(5);
      expect(cy.elements(IMPACT_CLASSES.map((c) => `.${c}`).join(','))).toHaveLength(0);
    });

    it('iki ucu da ekipte olan kenar soluklaşmaz, diğerleri soluklaşır', () => {
      renderWithProviders(<DependencyMap graph={examples.graph} teamServices={hesap} />);
      const cy = lastCy();

      cy.edges().forEach((edge) => {
        const inside = hesap.has(edge.source().id()) && hesap.has(edge.target().id());
        expect(edge.hasClass('team-none')).toBe(!inside);
      });
    });

    it('vurgu kalkınca sınıflar temizlenir, harita yeniden kurulmaz', () => {
      const { rerender } = renderWithProviders(<DependencyMap graph={examples.graph} teamServices={hesap} />);
      const cy = lastCy();
      rerender(<DependencyMap graph={examples.graph} teamServices={null} />);

      expect(lastCy()).toBe(cy);
      expect(cy.elements('.team-member, .team-none')).toHaveLength(0);
    });
  });

  describe('yeni veri (yeni toplama turu)', () => {
    const positions = () =>
      Object.fromEntries(lastCy().nodes().map((n) => [n.id(), { ...n.position() }]));

    /** S3 sonrası: #9 TRACE alır ve kesinleşir; düğüm kümesi aynı. */
    function afterS3(): GraphResponse {
      const g = structuredClone(examples.graph);
      Object.assign(g.edges.find((e) => e.id === 'transfer->notification')!, {
        sources: ['TRACE', 'STATIC'], confidence: 8, class: 'KESIN',
      });
      return g;
    }

    it('düğüm kümesi aynıysa harita yeniden kurulmaz, yerleşim çalışmaz, konum ve boyama korunur', () => {
      const { rerender } = renderWithProviders(<DependencyMap graph={examples.graph} impact={examples.impact} />);
      const cy = lastCy();
      const before = positions();
      const layout = vi.spyOn(cy, 'layout');
      const fit = vi.spyOn(cy, 'fit');

      rerender(<DependencyMap graph={afterS3()} impact={examples.impact} />);

      // Nesnenin kendisi karşılaştırılmaz: başarısızlıkta Cytoscape örneğinin dökümü belleği taşırır.
    expect(lastCy() === cy).toBe(true);
      expect(layout).not.toHaveBeenCalled();
      expect(fit).not.toHaveBeenCalled();
      expect(positions()).toEqual(before);
      const edge9 = cy.getElementById('transfer->notification');
      expect(edge9.data('dependencyClass')).toBe('KESIN');
      expect(edge9.data('confidence')).toBe(8);
      expect(edge9.hasClass('kesin')).toBe(true);
      expect(edge9.hasClass('potansiyel')).toBe(false);
      expect(cy.getElementById('account').hasClass('impact-changed')).toBe(true);
    });

    it('değişen düğüm alanları (ör. risk seviyesi) yerinde güncellenir', () => {
      const { rerender } = renderWithProviders(<DependencyMap graph={examples.graph} />);
      const g = structuredClone(examples.graph);
      g.nodes.find((n) => n.id === 'ledger')!.riskLevel = 'ORTA';

      rerender(<DependencyMap graph={g} />);

      expect(lastCy().getElementById('ledger').data('riskLevel')).toBe('ORTA');
    });

    it('düğüm kümesi değişince eklenen ve kalkan elemanlar işlenir, yerleşim yeniden çalışır', () => {
      const { rerender } = renderWithProviders(<DependencyMap graph={examples.graph} />);
      const cy = lastCy();
      const layout = vi.spyOn(cy, 'layout');
      const g = structuredClone(examples.graph);
      g.nodes = g.nodes.filter((n) => n.id !== 'core-banking');
      g.edges = g.edges.filter((e) => e.target !== 'core-banking');

      rerender(<DependencyMap graph={g} />);

      // Nesnenin kendisi karşılaştırılmaz: başarısızlıkta Cytoscape örneğinin dökümü belleği taşırır.
    expect(lastCy() === cy).toBe(true);
      expect(cy.nodes()).toHaveLength(7);
      expect(cy.getElementById('ledger->core-banking').empty()).toBe(true);
      expect(layout).toHaveBeenCalledTimes(1);
    });
  });

  describe('harita alanı', () => {
    const positions = () =>
      Object.fromEntries(lastCy().nodes().map((n) => [n.id(), { ...n.position() }]));
    const original = window.ResizeObserver;
    afterEach(() => {
      window.ResizeObserver = original;
    });

    it('kapsayıcı boyutu değişince yeniden boyutlanır ve sığdırılır', () => {
      const callbacks: ResizeObserverCallback[] = [];
      window.ResizeObserver = class {
        constructor(cb: ResizeObserverCallback) {
          callbacks.push(cb);
        }
        observe() {}
        unobserve() {}
        disconnect() {}
      } as unknown as typeof ResizeObserver;

      renderWithProviders(<DependencyMap graph={examples.graph} />);
      const cy = lastCy();
      const resize = vi.spyOn(cy, 'resize');
      const fit = vi.spyOn(cy, 'fit');

      expect(callbacks).toHaveLength(1);
      callbacks[0]!([], {} as ResizeObserver);

      expect(resize).toHaveBeenCalled();
      expect(fit).toHaveBeenCalled();
    });

    it('alt panel açılıp kapanınca (kapsayıcı küçülüp büyüyünce) düğüm konumları korunur, tüm graf sığdırılır', () => {
      const callbacks: ResizeObserverCallback[] = [];
      window.ResizeObserver = class {
        constructor(cb: ResizeObserverCallback) {
          callbacks.push(cb);
        }
        observe() {}
        unobserve() {}
        disconnect() {}
      } as unknown as typeof ResizeObserver;

      renderWithProviders(<DependencyMap graph={examples.graph} />);
      const cy = lastCy();
      const before = positions();
      const layout = vi.spyOn(cy, 'layout');
      const fit = vi.spyOn(cy, 'fit');

      callbacks[0]!([], {} as ResizeObserver);
      callbacks[0]!([], {} as ResizeObserver);

      expect(positions()).toEqual(before);
      expect(layout).not.toHaveBeenCalled();
      // Hedef verilmezse Cytoscape tüm elemanları, etiketler dahil sınır kutusuyla sığdırır.
      expect(fit).toHaveBeenCalledTimes(2);
      expect(fit.mock.calls[0]![0]).toBeUndefined();
      expect(fit.mock.calls[0]![1]).toBeGreaterThan(0);
    });
  });
});
