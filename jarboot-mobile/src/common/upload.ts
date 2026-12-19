/**
 * 文件上传（与 PC 端 FileUploadClient 同协议）：
 *   ws(s)://<host>/jarboot/upload/ws?params=<base64url(JSON)>
 * 服务端每帧回 JSON `UploadFileInfo{uploadSize,totalSize,event?,errorMsg?}`，
 * `event==='send'`（或首帧）时客户端发送 4000 字节二进制块，一次最多 sendCountOnce 块；
 * `uploadSize >= totalSize` 即完成；`errorMsg` 非空视为失败。
 */

/** 单个二进制块大小（字节） */
export const UPLOAD_CHUNK_SIZE = 4000;

export type UploadMode = 'home' | 'service' | 'workspace' | '';

export interface UploadFileInfo {
  id?: string;
  filename?: string;
  clusterHost?: string;
  md5?: string;
  dstPath?: string;
  totalSize: number;
  uploadSize: number;
  event?: string;
  errorMsg?: string;
  pause?: boolean;
}

export interface UploadOptions {
  uploadMode: UploadMode;
  /** 目标目录（服务端在其下保存 filename） */
  dstPath: string;
  baseDir?: string;
  clusterHost?: string;
  relativePath?: string;
  onProgress?: (sent: number, total: number) => void;
}

/** 速率（MB/s）→ 每轮发送的块数：10MB/s ≈ 2622 块 */
export function computeSendCountOnce(speedMb = 10) {
  const speed = !speedMb || speedMb <= 0 ? 10 : speedMb;
  return Math.ceil((speed * 1024 * 1024) / UPLOAD_CHUNK_SIZE);
}

/** UTF-8 → base64url（无填充，+ / 替换为 - _），与 PC 端 Base64.base64UrlEncode 一致 */
export function base64UrlEncode(text: string) {
  const bytes = new TextEncoder().encode(text);
  let binary = '';
  for (let i = 0; i < bytes.length; i++) binary += String.fromCharCode(bytes[i]);
  return btoa(binary).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}

function uploadHost() {
  return import.meta.env.DEV ? `${location.hostname}:9899` : location.host;
}

/**
 * 上传单个文件，完成后 resolve；失败 / 中途断开 reject。
 * 不支持暂停续传（移动端导入场景文件小，无需分片续传）。
 */
export function uploadFile(file: File, opts: UploadOptions): Promise<UploadFileInfo> {
  return new Promise((resolve, reject) => {
    const relativePath = opts.relativePath ?? '';
    const dstPath = `${opts.dstPath.replace(/\/+$/, '')}/${relativePath || file.name}`;
    const params = {
      filename: file.name,
      totalSize: file.size,
      dstPath,
      uploadMode: opts.uploadMode,
      baseDir: opts.baseDir ?? '',
      clusterHost: opts.clusterHost ?? '',
      sendCountOnce: computeSendCountOnce(),
      relativePath,
    };
    const protocol = location.protocol === 'https:' ? 'wss' : 'ws';
    const url = `${protocol}://${uploadHost()}/jarboot/upload/ws?params=${base64UrlEncode(JSON.stringify(params))}`;
    const ws = new WebSocket(url);
    ws.binaryType = 'arraybuffer';

    let done = false;
    let started = false;
    let sent = 0;

    const finish = (err?: Error, info?: UploadFileInfo) => {
      if (done) return;
      done = true;
      try {
        ws.close();
      } catch {
        /* ignore */
      }
      if (err) reject(err);
      else resolve(info!);
    };

    const sendChunks = (ack: number) => {
      if (done) return;
      // 以服务端已确认的字节数为基准续发，避免本地计数与服务端不一致时漏发/重发
      sent = Math.max(sent, ack);
      const count = params.sendCountOnce;
      for (let i = 0; i < count && !done; i++) {
        if (sent >= file.size) return;
        const end = Math.min(sent + UPLOAD_CHUNK_SIZE, file.size);
        if (ws.bufferedAmount > 4 * 1024 * 1024) {
          // 发送缓冲过大时稍后再继续，等待服务端下一次 ack
          return;
        }
        ws.send(file.slice(sent, end));
        sent = end;
      }
    };

    ws.onopen = () => {
      opts.onProgress?.(0, file.size);
    };
    ws.onmessage = e => {
      if (typeof e.data !== 'string') return;
      let info: UploadFileInfo;
      try {
        info = JSON.parse(e.data) as UploadFileInfo;
      } catch {
        return;
      }
      if (info.errorMsg) {
        finish(new Error(info.errorMsg), info);
        return;
      }
      opts.onProgress?.(info.uploadSize ?? sent, info.totalSize ?? file.size);
      if ((info.uploadSize ?? 0) >= (info.totalSize ?? file.size)) {
        opts.onProgress?.(info.totalSize ?? file.size, info.totalSize ?? file.size);
        finish(undefined, info);
        return;
      }
      // 首帧或服务端要求继续发送
      if (!started || info.event === 'send') {
        started = true;
        setTimeout(() => sendChunks(info.uploadSize ?? 0), 0);
      }
    };
    ws.onerror = () => finish(new Error('upload failed'));
    ws.onclose = () => finish(new Error('upload connection closed'));
  });
}

/** 把 Blob 保存为文件（移动端：生成 blob URL 后触发 <a download> 点击） */
export function saveBlob(blob: Blob, fileName: string) {
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = fileName;
  a.rel = 'noopener';
  document.body.appendChild(a);
  a.click();
  a.remove();
  setTimeout(() => URL.revokeObjectURL(url), 30000);
}
