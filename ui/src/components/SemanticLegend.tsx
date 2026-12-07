import { Badge, Group } from '@mantine/core';
import { semanticKeys, semantics } from '../theme/semantics';

export function SemanticLegend() {
  return (
    <Group gap={6} aria-label="Anlam sözlüğü">
      {semanticKeys.map((key) => {
        const def = semantics[key];
        return (
          <Badge key={key} color={def.badge.mantineColor} variant="light" title={def.description}>
            {def.badge.text}
          </Badge>
        );
      })}
    </Group>
  );
}
