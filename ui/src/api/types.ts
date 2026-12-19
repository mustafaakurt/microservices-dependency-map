// REST API Sözleşmesi (docs/5. REST API Sözleşmesi.md) ile birebir tipler.
// Sözleşmede yapısı yazılmayan biçimler docs/api-examples/README.md'deki varsayımlara göre tiplenir.

export type DependencyClass = 'KESIN' | 'POTANSIYEL';
export type RiskLevel = 'YUKSEK' | 'ORTA' | 'DUSUK';
export type DataSource = 'TRACE' | 'STATIC' | 'MANUAL';
export type Granularity = 'SERVICE' | 'ENDPOINT';
export type IngestState = 'IDLE' | 'RUNNING' | 'FAILED';
export type SourceState = 'OK' | 'FAILED';
export type GraphView = 'dependencies' | 'full';

export type ApiErrorCode =
  | 'INVALID_PARAMETER'
  | 'SERVICE_NOT_FOUND'
  | 'ENDPOINT_NOT_FOUND'
  | 'INGEST_RUNNING'
  | 'GRAPH_NOT_READY';

/** Tüm hatalarda aynı gövde (bölüm 1). */
export interface ApiError {
  status: number;
  /** Sözleşmedeki kodlar dışında bir kod gelebilir (örn. ağ hatası için istemcinin ürettiği). */
  code: ApiErrorCode | (string & {});
  message: string;
  hint: string;
}

// GET /graph

export interface GraphNode {
  id: string;
  /** `view=dependencies` için SERVICE; `full` görünümde Endpoint ve Topic düğümleri de gelir. */
  type: string;
  label: string;
  team: string;
  domain: string;
  tier: number;
  external: boolean;
  riskScore: number;
  riskLevel: RiskLevel;
  inCycle: boolean;
  spofCandidate: boolean;
}

export interface GraphEdge {
  id: string;
  /** Bağımlı olan servis (A, B'yi çağırıyorsa A). */
  source: string;
  /** Bağımlı olunan servis. */
  target: string;
  type: string;
  /** CONSUMES kenarlarında topic anahtarları (ör. "kafka:transfer.completed"); diğerlerinde null. */
  via: string[] | null;
  sources: DataSource[];
  confidence: number;
  class: DependencyClass;
  /** Trace verisi yoksa (yalnızca STATIC veya MANUAL kaynak) null. */
  callCount: number | null;
  errorRate: number | null;
  p95Ms: number | null;
  lastSeen: string | null;
}

export interface GraphResponse {
  nodes: GraphNode[];
  edges: GraphEdge[];
  generatedAt: string;
}

export interface GraphParams {
  view?: GraphView;
  minConfidence?: number;
  includeExternal?: boolean;
}

// GET /services

export interface ServiceSummary {
  name: string;
  team: string;
  domain: string;
  tier: number;
  external: boolean;
  riskScore: number;
  riskLevel: RiskLevel;
}

// GET /services/{name}
// Sözleşme alanları sayar; eleman biçimleri docs/api-examples/README.md "Sözleşmede açık olan" bölümündedir.

export interface ServiceDependency {
  service: string;
  type: string;
  confidence: number;
  class: DependencyClass;
  sources: DataSource[];
  /** CONSUMES ilişkisinde topic anahtarları; CALLS'ta boş liste. */
  via: string[];
}

export interface ServiceEndpoint {
  method: string;
  path: string;
  callers: string[];
}

export interface ServiceDetail extends Omit<ServiceSummary, 'name'> {
  name: string;
  contact: string;
  dependsOn: ServiceDependency[];
  dependents: ServiceDependency[];
  endpoints: ServiceEndpoint[];
  topics: { publishes: string[]; consumes: string[] };
  /** Gelen CALLS kenarlarından birleştirilir; trace yoksa alanlar null. */
  metrics: { callCount: number | null; errorRate: number | null; p95Ms: number | null };
}

// GET /impact

export interface ImpactSummary {
  riskScore: number;
  riskLevel: RiskLevel;
  certainCount: number;
  potentialCount: number;
  impactedTeams: number;
  truncated: boolean;
  spofCandidate: boolean;
  inCycle: boolean;
}

export interface ImpactedService {
  service: string;
  /** 1 = doğrudan, > 1 = dolaylı. */
  distance: number;
  strength: number;
  class: DependencyClass;
  path: string[];
  team: string;
  domain: string;
  contact: string;
  tier: number;
}

export interface ImpactTeam {
  team: string;
  contact: string;
  services: string[];
}

export interface RiskFactor {
  factor: string;
  name: string;
  raw: number;
  weight: number;
  points: number;
}

export interface ImpactResponse {
  service: string;
  endpoint: string | null;
  depth: number;
  granularity: Granularity;
  summary: ImpactSummary;
  impacted: ImpactedService[];
  teams: ImpactTeam[];
  riskBreakdown: RiskFactor[];
  warnings: string[];
  generatedAt: string;
}

export interface ImpactParams {
  service: string;
  endpoint?: string;
  depth?: number;
}

// GET /criticality

export interface CriticalityRow {
  rank: number;
  service: string;
  riskScore: number;
  riskLevel: RiskLevel;
  certainImpact: number;
  potentialImpact: number;
  fanIn: number;
  fanOut: number;
  betweenness: number;
  callVolume: number;
  spofCandidate: boolean;
  inCycle: boolean;
  team: string;
  tier: number;
  /** Dış sistem etiketi için (Analiz Kuralları bölüm 1). */
  external: boolean;
}

/** Skor azalan, eşitlikte servis adına göre sıralı; katalogdaki tüm servisler. */
export type CriticalityResponse = CriticalityRow[];

// GET /cycles

export interface Cycle {
  id: number;
  /** Alfabetik. */
  services: string[];
  /** Üyeler arasındaki DEPENDS_ON kenarları; biçim /graph kenarıyla aynı. */
  edges: GraphEdge[];
}

export type CyclesResponse = Cycle[];

// GET /teams

/** Gruplama /impact cevabındaki teams[] ile aynı kuraldır (ekip ve iletişim birlikte). */
export interface Team {
  team: string;
  contact: string;
  domains: string[];
  services: string[];
}

export type TeamsResponse = Team[];

// GET /config

export interface AnalysisConfig {
  analysis: { defaultDepth: number; maxDepth: number; certainThreshold: number; spofImpactRatio: number };
  confidence: {
    traceScore: number;
    manualScore: number;
    staticScore: number;
    staleTraceScore: number;
    frequencyThreshold: number;
    staleDays: number;
  };
  risk: {
    weights: { impact: number; tier: number; fanIn: number; betweenness: number; callVolume: number };
    levels: { high: number; medium: number };
    tierFactors: { tier1: number; tier2: number; tier3: number };
  };
  catalog: { defaultTier: number };
}

// GET /ingest/status

// İlk turdan önce lastRunAt, lastRunDurationMs ve counts null, sources boştur
// (docs/api-examples/ingest-status-initial.json). Kurulu olmayan kaynak sources'ta görünmez.
export interface IngestStatus {
  state: IngestState;
  lastRunAt: string | null;
  lastRunDurationMs: number | null;
  windowMinutes: number;
  sources: Partial<Record<DataSource, SourceState>>;
  counts: { services: number; edges: number; dependsOn: number } | null;
  warnings: string[];
  graphReady: boolean;
}
