import { MsgEvent } from '@/types';
import type { FuncCode, MsgData, MsgReq } from '@/types';
import { useAppStore } from '@/stores/app';

const PROTOCOL_SPLIT = '\r';
type Handler = (data: MsgData) => void;

/**
 * 与后端 /jarboot/main/service/ws 通信的 WebSocket 客户端（移动端精简实现）。
 * 协议：文本帧 `sid\r<event>\r<body>`，请求为 JSON（最大 2048 字符）。
 * 断线后按指数退避自动重连；重连成功触发 MsgEvent.RECONNECTED。
 */
class WsClient {
  private ws: WebSocket | null = null;
  private handlers = new Map<number, Set<Handler>>();
  private retry = 0;
  private timer: ReturnType<typeof setTimeout> | null = null;
  private pingTimer: ReturnType<typeof setTimeout> | null = null;
  private pending: MsgReq[] = [];

  get isOpen() {
    return this.ws?.readyState === WebSocket.OPEN;
  }

  private url() {
    const protocol = location.protocol === 'https:' ? 'wss' : 'ws';
    // 开发态直连调试后端；生产态同源
    const host = import.meta.env.DEV ? `${location.hostname}:9899` : location.host;
    return `${protocol}://${host}/jarboot/main/service/ws`;
  }

  connect() {
    if (this.ws && (this.ws.readyState === WebSocket.OPEN || this.ws.readyState === WebSocket.CONNECTING)) {
      return;
    }
    const app = useAppStore();
    app.wsState = 'connecting';
    const ws = new WebSocket(this.url());
    this.ws = ws;
    ws.onopen = () => {
      app.wsState = 'open';
      const reconnected = this.retry > 0;
      this.retry = 0;
      this.ping();
      this.pending.splice(0).forEach(m => this.rawSend(m));
      if (reconnected) {
        this.emit({ event: MsgEvent.RECONNECTED, sid: '', body: '' });
      }
    };
    ws.onmessage = e => this.onMessage(e);
    ws.onclose = () => {
      app.wsState = 'closed';
      this.scheduleReconnect();
    };
    ws.onerror = () => {
      // onclose 会紧随其后触发，这里不重复处理
    };
  }

  close() {
    if (this.timer) clearTimeout(this.timer);
    if (this.pingTimer) clearTimeout(this.pingTimer);
    this.timer = this.pingTimer = null;
    this.ws?.close();
    this.ws = null;
    useAppStore().wsState = 'closed';
  }

  private scheduleReconnect() {
    if (this.timer) return;
    const delay = Math.min(15000, 1000 * 2 ** this.retry++);
    this.timer = setTimeout(() => {
      this.timer = null;
      this.connect();
    }, delay);
  }

  private ping() {
    if (!this.isOpen) return;
    this.ws!.send('ping');
    this.pingTimer = setTimeout(() => this.ping(), 50000);
  }

  private onMessage(e: MessageEvent) {
    if (typeof e.data !== 'string' || e.data === 'ping') return;
    const i = e.data.indexOf(PROTOCOL_SPLIT);
    if (i === -1) return;
    const sid = i === 0 ? '' : e.data.substring(0, i);
    const k = e.data.indexOf(PROTOCOL_SPLIT, i + 1);
    if (k === -1) return;
    const event = parseInt(e.data.substring(i + 1, k));
    this.emit({ event, sid, body: e.data.substring(k + 1) });
  }

  private emit(data: MsgData) {
    this.handlers.get(data.event)?.forEach(h => {
      try {
        h(data);
      } catch (err) {
        console.error('ws handler error', err);
      }
    });
  }

  on(event: MsgEvent, handler: Handler) {
    let set = this.handlers.get(event);
    if (!set) {
      set = new Set();
      this.handlers.set(event, set);
    }
    set.add(handler);
    return () => this.off(event, handler);
  }

  off(event: MsgEvent, handler: Handler) {
    const set = this.handlers.get(event);
    set?.delete(handler);
    if (set && set.size === 0) this.handlers.delete(event);
  }

  send(req: MsgReq) {
    if (!this.isOpen) {
      this.connect();
      if (this.pending.length < 50) this.pending.push(req);
      return false;
    }
    this.rawSend(req);
    return true;
  }

  callFunc(func: FuncCode, sid: string, host: string, body = '') {
    return this.send({ host, service: '', sid, body, func });
  }

  private rawSend(req: MsgReq) {
    const text = JSON.stringify(req);
    if (text.length > 2048) {
      console.warn('ws message exceeds 2048 chars, dropped');
      return;
    }
    this.ws!.send(text);
  }
}

export const ws = new WsClient();
