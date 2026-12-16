import { Badge, Group, ScrollArea, Table, Text, UnstyledButton } from '@mantine/core';
import {
  type ColumnDef,
  type SortingState,
  flexRender,
  getCoreRowModel,
  getSortedRowModel,
  useReactTable,
} from '@tanstack/react-table';
import { type KeyboardEvent, useEffect, useMemo, useRef, useState } from 'react';
import type { CriticalityRow, Cycle } from '../../api/types';
import { semantics } from '../../theme/semantics';
import { RiskLevelBadge } from '../RiskLevelBadge';

export interface CriticalityTableProps {
  rows: CriticalityRow[];
  /** GET /cycles; döngü rozetinin ipucunda üyeleri göstermek için. Yoksa rozet yine inCycle'dan gelir. */
  cycles?: Cycle[];
  selected: string | null;
  onSelect: (service: string) => void;
  /** fanOut, betweenness ve callVolume sütunları; anahtar panelin sekme satırında durur. */
  showDetails?: boolean;
}

const score = new Intl.NumberFormat('tr-TR', { minimumFractionDigits: 1, maximumFractionDigits: 1 });
const integer = new Intl.NumberFormat('tr-TR', { maximumFractionDigits: 0 });

/** Ayrıntılı sütunlar: varsayılan görünümde gizlidir. */
const DETAIL_COLUMNS = ['fanOut', 'betweenness', 'callVolume'] as const;

// Eşit skorda (veya eşit değerde) satırlar servis adına göre sıralanır; sözleşmedeki varsayılanla aynı.
const TIE_BREAK = { id: 'service', desc: false };
const DEFAULT_SORTING: SortingState = [{ id: 'riskScore', desc: true }, TIE_BREAK];

function sortingFor(columnId: string, desc: boolean): SortingState {
  return columnId === TIE_BREAK.id ? [{ id: columnId, desc }] : [{ id: columnId, desc }, TIE_BREAK];
}

function cycleTitle(service: string, cycles: Cycle[] | undefined): string {
  const cycle = cycles?.find((c) => c.services.includes(service));
  return cycle ? `${semantics.cycle.label}. Döngü üyeleri: ${cycle.services.join(', ')}` : semantics.cycle.description;
}

function buildColumns(cycles: Cycle[] | undefined): ColumnDef<CriticalityRow>[] {
  return [
    { id: 'rank', accessorKey: 'rank', header: 'Sıra', sortDescFirst: false },
    {
      id: 'service',
      accessorKey: 'service',
      header: 'Servis',
      sortDescFirst: false,
      cell: ({ getValue }) => <Text fw={600} size="sm">{getValue<string>()}</Text>,
    },
    {
      id: 'riskScore',
      accessorKey: 'riskScore',
      header: 'Risk',
      sortDescFirst: true,
      cell: ({ row }) => (
        <Group gap={8} wrap="nowrap" justify="flex-end">
          <Text size="sm" w={36} ta="right" style={{ fontVariantNumeric: 'tabular-nums' }}>
            {score.format(row.original.riskScore)}
          </Text>
          <RiskLevelBadge level={row.original.riskLevel} size="sm" />
        </Group>
      ),
    },
    { id: 'certainImpact', accessorKey: 'certainImpact', header: 'Kesin etki', sortDescFirst: true },
    { id: 'potentialImpact', accessorKey: 'potentialImpact', header: 'Potansiyel etki', sortDescFirst: true },
    { id: 'fanIn', accessorKey: 'fanIn', header: 'Fan-in', sortDescFirst: true },
    { id: 'fanOut', accessorKey: 'fanOut', header: 'Fan-out', sortDescFirst: true },
    {
      id: 'betweenness',
      accessorKey: 'betweenness',
      header: 'Aracılık (betweenness)',
      sortDescFirst: true,
      cell: ({ getValue }) => score.format(getValue<number>()),
    },
    {
      id: 'callVolume',
      accessorKey: 'callVolume',
      header: 'Çağrı hacmi',
      sortDescFirst: true,
      cell: ({ getValue }) => integer.format(getValue<number>()),
    },
    { id: 'team', accessorKey: 'team', header: 'Ekip', sortDescFirst: false },
    {
      id: 'flags',
      header: 'İşaretler',
      enableSorting: false,
      cell: ({ row }) => {
        const r = row.original;
        return (
          <Group gap={6} wrap="nowrap">
            {r.spofCandidate ? (
              <Badge color={semantics.spof.badge.mantineColor} variant="light" title={semantics.spof.description}>
                {semantics.spof.badge.text}
              </Badge>
            ) : null}
            {r.inCycle ? (
              <Badge color={semantics.cycle.badge.mantineColor} variant="light" title={cycleTitle(r.service, cycles)}>
                {semantics.cycle.badge.text}
              </Badge>
            ) : null}
            {r.external ? (
              <Badge color="gray" variant="outline" title="Katalogda dış sistem olarak tanımlı; platformun dışında çalışır">
                Dış sistem
              </Badge>
            ) : null}
          </Group>
        );
      },
    },
  ];
}

const NUMERIC_COLUMNS = new Set([
  'rank', 'riskScore', 'certainImpact', 'potentialImpact', 'fanIn', 'fanOut', 'betweenness', 'callVolume',
]);

export function CriticalityTable({ rows, cycles, selected, onSelect, showDetails = false }: CriticalityTableProps) {
  const [sorting, setSorting] = useState<SortingState>(DEFAULT_SORTING);
  const columns = useMemo(() => buildColumns(cycles), [cycles]);
  const columnVisibility = useMemo(
    () => Object.fromEntries(DETAIL_COLUMNS.map((id) => [id, showDetails])),
    [showDetails],
  );

  const table = useReactTable({
    data: rows,
    columns,
    state: { sorting, columnVisibility },
    onSortingChange: setSorting,
    getCoreRowModel: getCoreRowModel(),
    getSortedRowModel: getSortedRowModel(),
    getRowId: (row) => row.service,
  });

  // Haritada seçilen servis tabloda da görünür olsun (iki yönlü seçim).
  const rowRefs = useRef(new Map<string, HTMLTableRowElement>());
  useEffect(() => {
    if (selected === null) return;
    const row = rowRefs.current.get(selected);
    if (row && typeof row.scrollIntoView === 'function') row.scrollIntoView({ block: 'nearest' });
  }, [selected]);

  const primary = sorting[0];
  const onRowKeyDown = (event: KeyboardEvent<HTMLTableRowElement>, service: string) => {
    if (event.key === 'Enter' || event.key === ' ') {
      event.preventDefault();
      onSelect(service);
    }
  };

  return (
    <ScrollArea h="100%" type="auto" offsetScrollbars>
        <Table stickyHeader highlightOnHover verticalSpacing={4} aria-label="Kritiklik sıralaması">
          <Table.Thead>
            {table.getHeaderGroups().map((group) => (
              <Table.Tr key={group.id}>
                {group.headers.map((header) => {
                  const column = header.column;
                  const isPrimary = primary?.id === column.id;
                  const ariaSort = isPrimary ? (primary.desc ? 'descending' : 'ascending') : undefined;
                  const label = flexRender(column.columnDef.header, header.getContext());
                  return (
                    <Table.Th
                      key={header.id}
                      aria-sort={ariaSort}
                      style={{ whiteSpace: 'nowrap', textAlign: NUMERIC_COLUMNS.has(column.id) ? 'right' : undefined }}
                    >
                      {column.getCanSort() ? (
                        <UnstyledButton
                          fz="sm"
                          fw={700}
                          onClick={() =>
                            setSorting(
                              isPrimary
                                ? sortingFor(column.id, !primary.desc)
                                : sortingFor(column.id, column.getFirstSortDir() === 'desc'),
                            )
                          }
                        >
                          {label}
                          <span aria-hidden style={{ marginLeft: 4, opacity: isPrimary ? 1 : 0.3 }}>
                            {isPrimary && !primary.desc ? '▲' : '▼'}
                          </span>
                        </UnstyledButton>
                      ) : (
                        label
                      )}
                    </Table.Th>
                  );
                })}
              </Table.Tr>
            ))}
          </Table.Thead>
          <Table.Tbody>
            {table.getRowModel().rows.map((row) => {
              const service = row.original.service;
              const isSelected = service === selected;
              return (
                <Table.Tr
                  key={row.id}
                  ref={(el) => {
                    if (el) rowRefs.current.set(service, el);
                    else rowRefs.current.delete(service);
                  }}
                  data-service={service}
                  tabIndex={0}
                  aria-selected={isSelected}
                  onClick={() => onSelect(service)}
                  onKeyDown={(event) => onRowKeyDown(event, service)}
                  style={{
                    cursor: 'pointer',
                    // Seçim yalnızca renkle değil, sol kenardaki çizgiyle de belirtilir.
                    backgroundColor: isSelected ? 'var(--mantine-primary-color-light)' : undefined,
                    boxShadow: isSelected ? 'inset 4px 0 0 var(--mantine-primary-color-filled)' : undefined,
                  }}
                >
                  {row.getVisibleCells().map((cell) => (
                    <Table.Td
                      key={cell.id}
                      style={{
                        whiteSpace: 'nowrap',
                        textAlign: NUMERIC_COLUMNS.has(cell.column.id) ? 'right' : undefined,
                        fontVariantNumeric: 'tabular-nums',
                      }}
                    >
                      {flexRender(cell.column.columnDef.cell, cell.getContext())}
                    </Table.Td>
                  ))}
                </Table.Tr>
              );
            })}
          </Table.Tbody>
        </Table>
    </ScrollArea>
  );
}
