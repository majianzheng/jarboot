import { Request } from '@/sdk';

const BASE = '/api/jarboot/plugin-ai';

/** 推理等级的一档：档位名 → 发给提供方的 API 参数值 */
export interface AiReasoningLevel {
  level: string;
  value: string;
}

/** 单个模型的参数配置（自定义提供方的模型列表就是它的集合） */
export interface AiModelSetting {
  /** 模型 ID（请求里的 model） */
  model: string;
  /** 显示名，可留空 */
  name?: string;
  /** 上下文窗口（token），为空用全局设置 */
  contextWindow?: number | null;
  /** 最大输出 token 数，为空用全局设置 */
  maxOutputTokens?: number | null;
  inputText?: boolean;
  inputImage?: boolean;
  /** 是否启用推理等级 */
  reasoningEnabled?: boolean;
  /** 档位 → API 参数值 */
  reasoningLevels?: AiReasoningLevel[];
}

/** API 协议：OpenAI Chat Completions（默认）/ OpenAI Responses / Anthropic Messages */
export type AiProtocol = 'openai-completions' | 'openai-responses' | 'anthropic';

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
  protocol: AiProtocol | string;
  displayName: string;
  /** 可用模型 ID（官方提供方来自 /models；自定义提供方 = modelSettings 的 ID） */
  models: string[];
  /** 用户维护的模型参数配置 */
  modelSettings?: AiModelSetting[];
  /** 用户从列表里删掉的模型 ID：再次获取可用模型时跳过 */
  hiddenModels?: string[];
  modelsFetchedAt?: number;
  configured: boolean;
}

export interface AiModelConfig {
  providers: AiProvider[];
  currentProvider: string;
  currentModel: string;
  /** 当前推理等级档位（模型启用推理等级时有效） */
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
}

export interface AiToolInfo {
  name: string;
  label: string;
  description: string;
  category: string;
}

export interface AiSessionMeta {
  id: string;
  title: string;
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
  /** 上下文压缩提示条（仅前端展示用，不是真实的聊天消息） */
  _type?: 'compaction';
  dropped?: number;
  summary?: string;
  /** 以下为前端流式渲染的临时状态 */
  _streaming?: boolean;
  _start?: number;
  _thinkStart?: number;
  _thinkMs?: number;
  /** 服务端持久化：assistant 思考耗时 / 总耗时 */
  thinkMs?: number;
  usage?: { promptTokens?: number; completionTokens?: number; totalTokens?: number };
  durationMs?: number;
  feedback?: 'like' | 'dislike' | null;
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

export const getConfig = () => Request.get<AiModelConfig>(`${BASE}/config`, {});
export const saveConfig = (cfg: AiModelConfig) => Request.put<AiModelConfig>(`${BASE}/config`, cfg);
export const fetchModels = (provider: string, apiKey?: string, baseUrl?: string) =>
  Request.post<string[]>(`${BASE}/models`, { provider, apiKey: apiKey || '', baseUrl: baseUrl || '' });

/** 协议显示名 */
export const protocolLabel = (p?: string) =>
  p === 'openai-responses' ? 'OpenAI Responses' : p === 'anthropic' ? 'Anthropic Messages' : 'OpenAI 兼容（Chat Completions）';

/** 当前模型对应的模型配置（没有则 null） */
export function currentModelSetting(cfg: AiModelConfig | null | undefined): AiModelSetting | null {
  if (!cfg) return null;
  const p = (cfg.providers || []).find(x => x.key === cfg.currentProvider);
  return (p?.modelSettings || []).find(s => s.model === cfg.currentModel) || null;
}
export const listTools = () => Request.get<AiToolInfo[]>(`${BASE}/tools`, {});
export const listSessions = () => Request.get<AiSessionMeta[]>(`${BASE}/sessions`, {});
export const createSession = () => Request.post<AiSession>(`${BASE}/sessions`, {});
export const getSession = (id: string) => Request.get<AiSession>(`${BASE}/sessions/${encodeURIComponent(id)}`, {});
export const deleteSession = (id: string) => Request.delete<boolean>(`${BASE}/sessions/${encodeURIComponent(id)}`, {});
export const truncateSession = (id: string, index: number) =>
  Request.put<boolean>(`${BASE}/sessions/${encodeURIComponent(id)}/truncate?index=${index}`, {});
export const uploadFile = (file: File) => Request.upload<AiAttachment>(`${BASE}/files`, file);
export const fileUrl = (id: string) => `${BASE}/files/${encodeURIComponent(id)}`;

/** 流式对话（NDJSON）：逐事件回调 */
export async function streamChat(
  body: { sessionId: string; message: string; reasoningLevel?: string; attachments?: AiAttachment[] },
  onEvent: (evt: any) => void,
  signal?: AbortSignal
) {
  const resp = await fetch(`${BASE}/chat`, {
    method: 'POST',
    credentials: 'same-origin',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(body),
    signal,
  });
  if (!resp.ok) {
    throw new Error('HTTP ' + resp.status);
  }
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
        /* ignore */
      }
    }
  }
}
