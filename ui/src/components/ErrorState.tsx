import { Alert, Code, Text } from '@mantine/core';
import { toApiError } from '../api/errors';

interface ErrorStateProps {
  error: unknown;
  title?: string;
}

// Kullanıcının ne yapacağını değiştiren iki durum ayrı başlıkla gösterilir; geri kalanlar genel başlıkla.
const KNOWN_ERRORS: Record<string, { title: string; color: string }> = {
  GRAPH_NOT_READY: { title: 'Graf henüz hazır değil', color: 'yellow' },
  NETWORK_ERROR: { title: 'Platforma ulaşılamadı', color: 'red' },
};

/** Sözleşmedeki hata biçimini (code, message, hint) gösterir; sayfa çökmez. */
export function ErrorState({ error, title = 'Veri alınamadı' }: ErrorStateProps) {
  const apiError = toApiError(error);
  const known = KNOWN_ERRORS[apiError.code];
  return (
    <Alert color={known?.color ?? 'red'} variant="light" title={known?.title ?? title} role="alert">
      <Text size="sm">
        <Code>{apiError.code}</Code> {apiError.message}
      </Text>
      {apiError.hint ? (
        <Text size="sm" c="dimmed" mt={4}>
          {apiError.hint}
        </Text>
      ) : null}
    </Alert>
  );
}
