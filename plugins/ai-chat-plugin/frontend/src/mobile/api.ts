/**
 * ai-chat-plugin 移动端页面 API。
 *
 * 与 PC 版 `src/api/ai-chat.ts` 使用同一套服务端接口（/api/jarboot/plugin-ai），
 * 但请求走移动端 SDK（window.JarbootMobile.request），不依赖 PC 的 window.Jarboot / Element Plus。
 */

const BASE = '/api/jarboot/plugin-ai';

/** 推理等级的一档：档位名 → 发给提供方的 API 参数值 */
export interface AiReasoningLevel {
  level: string;
  value: string;
}

export interface AiModelSetting {
  model: string;
  name?: string;
  contextWindow?: number | null;
  maxOutputTokens?: number | null;
  inputText?: boolean;
  inputImage?: boolean;
  reasoningEnabled?: boolean;
  reasoningLevels?: AiReasoningLevel[];
}

export interface AiProvider {
  key: string;
  label: string;
  custom: boolean;
  baseUrl: string;
  /** 官方提供方各协议对应的 API 地址（协议 → URL）；自定义提供方为空 */
  endpoints?: Record<string, string>;
  /** 官方提供方拉取模型列表用的地址（OpenAI 兼容 /models） */
  modelsUrl?: string;
  apiKey: string;
  protocol: string;
  displayName: string;
  models: string[];
  modelSettings?: AiModelSetting[];
  hiddenModels?: string[];
  modelsFetchedAt?: number;
  configured: boolean;
}

export interface AiModelConfig {
  providers: AiProvider[];
  currentProvider: string;
  currentModel: string;
  currentReasoningLevel?: string;
  enableReasoning: boolean;
  maxToolRounds: number;
  disabledTools: string[];
  enableCompact: boolean;
  compactThreshold: number;
  tokenizer: string;
  searchProviders: string[];
  parallelApiKey: string;
  scriptShell: string;
  scriptTimeoutSeconds: number;
  enableVision: boolean;
  enableScriptTool?: boolean;
  enableWorkspaceTool?: boolean;
}

/** 工具信息（GET /tools，与 PC 版同一接口） */
export interface AiToolInfo {
  name: string;
  label?: string;
  description?: string;
  category?: string;
}

export interface AiSessionMeta {
  id: string;
  title: string;
  /** 主对话（置顶、不可删除） */
  main?: boolean;
  createdAt: number;
  updatedAt: number;
  messageCount: number;
  compacted: boolean;
}

export interface AiAttachment {
  id: string;
  name: string;
  mime: string;
  size: number;
  kind: string;
  /** 仅本地待发送预览（object URL） */
  preview?: string;
}

export interface AiToolCall {
  id: string;
  tool: string;
  args: string;
  status: string;
  result?: string;
}

export interface AiChatMessage {
  role: string;
  content: string;
  reasoning?: string;
  tools?: AiToolCall[];
  files?: AiAttachment[];
  timestamp?: number;
  /** 上下文压缩提示条（仅前端展示用） */
  _type?: 'compaction';
  dropped?: number;
  summary?: string;
  /** 前端流式渲染临时状态 */
  _streaming?: boolean;
  _start?: number;
  _thinkStart?: number;
  _thinkMs?: number;
  _thinkOpen?: boolean;
  /** 渲染版本号：消息内容每次变化 +1，供列表 v-memo 判断是否需要重渲染 */
  _v?: number;
  /** 服务端持久化的耗时统计 */
  thinkMs?: number;
  durationMs?: number;
  usage?: { promptTokens?: number; completionTokens?: number; totalTokens?: number };
  blocks?: Array<{ type: string; text?: string; tool?: AiToolCall }>;
}

export interface AiSession {
  id: string;
  title: string;
  createdAt: number;
  updatedAt: number;
  summary?: string;
  summarizedCount?: number;
  messages: AiChatMessage[];
}

const sdk = () => window.JarbootMobile;

export const getConfig = () => sdk().request.get<AiModelConfig>(`${BASE}/config`, {});
export const saveConfig = (cfg: AiModelConfig) => sdk().request.put<AiModelConfig>(`${BASE}/config`, cfg);
export const listTools = () => sdk().request.get<AiToolInfo[]>(`${BASE}/tools`, {});
/** 从提供方的 /models 接口拉取模型列表（与 PC 版同一接口） */
export const fetchModels = (provider: string, apiKey?: string, baseUrl?: string) =>
  sdk().request.post<string[]>(`${BASE}/models`, { provider, apiKey: apiKey || '', baseUrl: baseUrl || '' });
export const listSessions = () => sdk().request.get<AiSessionMeta[]>(`${BASE}/sessions`, {});
/** 批量删除会话（主对话会被服务端忽略并跳过），返回实际删除数 */
export const deleteSessions = (ids: string[]) => sdk().request.del<number>(`${BASE}/sessions`, {}, { data: ids });
export const createSession = () => sdk().request.post<AiSession>(`${BASE}/sessions`, {});
export const getSession = (id: string) => sdk().request.get<AiSession>(`${BASE}/sessions/${encodeURIComponent(id)}`, {});
export const deleteSession = (id: string) => sdk().request.del<boolean>(`${BASE}/sessions/${encodeURIComponent(id)}`, {});
export const truncateSession = (id: string, index: number) =>
  sdk().request.put<boolean>(`${BASE}/sessions/${encodeURIComponent(id)}/truncate?index=${index}`, {});

export async function uploadFile(file: File): Promise<AiAttachment> {
  const fd = new FormData();
  fd.append('file', file);
  return sdk().request.post<AiAttachment>(`${BASE}/files`, fd);
}

export const fileUrl = (id: string) => `${BASE}/files/${encodeURIComponent(id)}`;

/** 当前模型对应的参数配置（没有则 null） */
export function currentModelSetting(cfg: AiModelConfig | null | undefined): AiModelSetting | null {
  if (!cfg) return null;
  const p = (cfg.providers || []).find(x => x.key === cfg.currentProvider);
  return (p?.modelSettings || []).find(s => s.model === cfg.currentModel) || null;
}

/** 流式对话（NDJSON）：逐事件回调 */
export async function streamChat(
  body: { sessionId: string; message: string; reasoningLevel?: string; attachments?: AiAttachment[] },
  onEvent: (evt: any) => void,
  signal?: AbortSignal,
) {
  const resp = await fetch(`${BASE}/chat`, {
    method: 'POST',
    credentials: 'same-origin',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(body),
    signal,
  });
  if (!resp.ok) throw new Error('HTTP ' + resp.status);
  const reader = resp.body!.getReader();
  const decoder = new TextDecoder();
  let buffer = '';
  for (;;) {
    const { done, value } = await reader.read();
    if (done) break;
    buffer += decoder.decode(value, { stream: true });
    const lines = buffer.split('\n');
    buffer = lines.pop() ?? '';
    for (const line of lines) {
      const l = line.trim();
      if (!l) continue;
      try {
        onEvent(JSON.parse(l));
      } catch {
        /* 忽略无法解析的片段 */
      }
    }
  }
}
