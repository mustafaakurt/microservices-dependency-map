import { Alert, Code, Text } from '@mantine/core';
import { toApiError } from '../api/errors';

interface ErrorStateProps {
  error: unknown;
  title?: string;
}

/** Sözleşmedeki hata biçimini (code, message, hint) gösterir; sayfa çökmez. */
export function ErrorState({ error, title = 'Veri alınamadı' }: ErrorStateProps) {
  const apiError = toApiError(error);
  return (
    <Alert color="red" variant="light" title={title} role="alert">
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
