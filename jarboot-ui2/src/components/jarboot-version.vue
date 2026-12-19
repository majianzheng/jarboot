<template>
  <div class="version-title" v-show="store.version">
    <el-badge
      :is-dot="state.hasNewVersion"
      class="ver-upgrade-badge"
      :title="state.hasNewVersion ? $t('UPGRADE_NEW_FOUND', { version: state.release?.latestVersion }) : undefined">
      <el-button link type="warning" @click="openUpgradeDialog">
        <template #icon><icon-pro icon="icon-upgrade" size="18px"></icon-pro></template>
        {{ $t('UPGRADE') }}
      </el-button>
    </el-badge>
    <el-button link icon="Service" type="primary" @click="state.dialog = true">{{ $t('HELP') }}</el-button>
    <el-dialog v-model="state.dialog" :title="$t('HELP')" width="680px" append-to-body>
      <el-form label-suffix=":" label-width="auto">
        <el-form-item :label="$t('SYS_VER')">
          <span>{{ formatVerTitle() }}</span>
        </el-form-item>
        <el-form-item :label="$t('MACHINE_CODE')">
          <span>{{ store.machineCode }}</span>
        </el-form-item>
        <el-form-item :label="$t('MENU_DOCS')">
          <el-link :href="DOCS_URL" type="primary" target="_blank">{{ DOCS_URL }}</el-link>
        </el-form-item>
        <el-form-item label="API">
          <el-link :href="getApiUrl()" type="primary" target="_blank">{{ getApiUrl() }}</el-link>
        </el-form-item>
        <el-form-item :label="$t('CLI_DOWNLOAD')">
          <el-link :href="state.cliDownloadUrl" type="primary" target="_blank">client-tools.zip</el-link>
        </el-form-item>
        <el-form-item :label="$t('OS')">
          <span>{{ store.os }}</span>
        </el-form-item>
        <el-form-item label="JAVA">
          <span>{{ store.jdk }}</span>
        </el-form-item>
        <el-form-item v-if="store.dev" label="DEV">
          <span>{{ store.dev ? $t('YES') : $t('NO') }}</span>
        </el-form-item>
        <el-form-item label="Git">
          <div>
            <div><el-link href="https://github.com/majianzheng/jarboot">https://github.com/majianzheng/jarboot</el-link></div>
            <div><el-link href="https://gitee.com/majz0908/jarboot">https://gitee.com/majz0908/jarboot</el-link></div>
          </div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="state.dialog = false">{{ $t('CLOSE') }}</el-button>
      </template>
    </el-dialog>
    <el-dialog
      v-model="state.upgradeDialog"
      :close-on-click-modal="false"
      :close-on-press-escape="false"
      :show-close="false"
      :title="$t('UPGRADE_OR_RESET')"
      width="680px"
      append-to-body
      @closed="clearForm"
      destroy-on-close>
      <el-form label-suffix=":" label-width="auto" :model="state.upgradeForm">
        <el-form-item :label="$t('SYS_VER')">
          <span>{{ formatVerTitle() }}</span>
        </el-form-item>
        <template v-if="store.inDocker">
          <el-form-item>
            <div style="width: 100%">
              <div>Docker jarboot image build and deploy script:</div>
              <file-editor :modelValue="dockerUpgradeHelp" readonly name="docker.sh"></file-editor>
            </div>
          </el-form-item>
          <el-form-item :label="$t('HELP')">
            <div style="width: 100%">
              <a style="margin-right: 15px" target="_blank" href="https://www.yuque.com/jarboot/usage/docker_install">Install docker in Linux</a>
              <a target="_blank" href="https://www.yuque.com/jarboot/usage/use_docker">Docker deploy</a>
            </div>
          </el-form-item>
        </template>
        <!-- 开发 / 调试模式：源码或 IDE 启动，不是发行包，安装包升级没有意义（后端也会拒绝） -->
        <template v-else-if="store.dev">
          <el-alert :title="$t('UPGRADE_DEV_MODE')" :description="$t('UPGRADE_DEV_MODE_DESC')" type="warning" show-icon :closable="false" />
        </template>
        <template v-else>
          <el-form-item :label="$t('INSTALL_PACKAGE')" v-if="!store.upgradeLoading">
            <el-radio-group v-model="state.upgradeForm.upgradePackage" :disabled="store.upgradeLoading">
              <el-radio :label="$t('PACKAGE_ONLINE')" :value="0"></el-radio>
              <el-radio :label="$t('PACKAGE_FROM_URL')" :value="1"></el-radio>
              <el-radio :label="$t('PACKAGE_FROM_LOCAL')" :value="2"></el-radio>
            </el-radio-group>
          </el-form-item>
          <!-- ---------------------------------------------- 在线升级：自动检查新版本、从 Gitee / GitHub 下载安装 ---------------------------------------------- -->
          <template v-if="!store.upgradeLoading && state.upgradeForm.upgradePackage === 0">
            <el-form-item :label="$t('CURRENT_VER')">
              <span>v{{ store.version }}</span>
            </el-form-item>
            <el-form-item :label="$t('LATEST_VER')">
              <div class="ver-check">
                <div v-if="state.checking" class="ver-check-line">
                  <el-text type="info">{{ $t('CHECKING') }}</el-text>
                </div>
                <div v-else-if="state.release?.latestVersion" class="ver-check-line">
                  <b>v{{ state.release.latestVersion }}</b>
                  <el-tag v-if="state.release.hasNewVersion" type="success" size="small" effect="plain">{{ $t('HAS_NEW_VERSION') }}</el-tag>
                  <el-tag v-else type="info" size="small" effect="plain">{{ $t('ALREADY_LATEST') }}</el-tag>
                  <el-link v-if="preferredRelease?.releaseNotesUrl" :href="preferredRelease.releaseNotesUrl" type="primary" target="_blank">
                    {{ $t('RELEASE_NOTES') }}
                  </el-link>
                  <el-button link type="primary" size="small" @click="checkUpdate(true)">{{ $t('RECHECK') }}</el-button>
                </div>
                <div v-else class="ver-check-line">
                  <el-text type="danger">{{ $t('CHECK_FAILED') }}</el-text>
                  <el-button link type="primary" size="small" @click="checkUpdate(true)">{{ $t('RETRY') }}</el-button>
                </div>
                <div v-if="state.release?.sources?.length" class="ver-sources">
                  <span v-for="s in state.release.sources" :key="s.source" class="ver-source" :class="{ ok: s.ok, bad: !s.ok }">
                    <i></i>
                    <span>{{ sourceLabel(s.source) }}</span>
                    <template v-if="s.ok">
                      <span>v{{ s.version }}</span>
                      <span v-if="s.assetName" class="ver-source-asset"
                        >{{ s.assetName }}{{ s.assetSize ? ` · ${formatSize(s.assetSize)}` : '' }}</span
                      >
                    </template>
                    <span v-else class="ver-source-err">{{ s.error || $t('CHECK_FAILED') }}</span>
                  </span>
                </div>
              </div>
            </el-form-item>
            <el-form-item :label="$t('UPGRADE_SOURCE')">
              <el-radio-group v-model="state.upgradeForm.source">
                <el-radio :label="$t('SOURCE_AUTO')" value="auto"></el-radio>
                <el-radio label="Gitee" value="gitee"></el-radio>
                <el-radio label="GitHub" value="github"></el-radio>
              </el-radio-group>
            </el-form-item>
            <el-form-item>
              <el-text type="info" size="small">{{ $t('ONLINE_UPGRADE_TIP', { name: onlineAssetName }) }}</el-text>
            </el-form-item>
          </template>
          <el-form-item v-if="!store.upgradeLoading && state.upgradeForm.upgradePackage === 1" :label="$t('PACKAGE_FROM_URL')">
            <el-input
              v-model="state.upgradeForm.url"
              placeholder="https:// ... /jarboot/releases/ ......  /jarboot-bin-v*.*.*.zip"
              :disabled="store.upgradeLoading"></el-input>
          </el-form-item>
          <el-form-item v-if="!store.upgradeLoading && state.upgradeForm.upgradePackage === 2" :label="$t('PACKAGE_FROM_LOCAL')">
            <el-upload
              drag
              ref="uploadRef"
              class="upgrade-uploader"
              action="/api/jarboot/upgrade/upload"
              v-model:file-list="state.upgradeForm.file"
              accept=".zip"
              :limit="1"
              :disabled="store.upgradeLoading"
              :auto-upload="false">
              <icon-pro icon="UploadFilled" class="el-icon--upload"></icon-pro>
              <div class="el-upload__text">Drop file here or <em>click to upload</em></div>
              <template #tip>
                <div class="el-upload__tip">zip file with a size less than 500MB</div>
              </template>
            </el-upload>
          </el-form-item>
          <el-form-item :label="$t('LATEST_VER_DOWNLOAD')">
            <div>
              <div>
                <a target="_blank" href="https://github.com/majianzheng/jarboot/releases">
                  【GitHub】： https://github.com/majianzheng/jarboot/releases
                </a>
              </div>
              <div>
                <a target="_blank" href="https://gitee.com/majz0908/jarboot/releases">
                  【Gitee】： https://gitee.com/majz0908/jarboot/releases
                </a>
              </div>
            </div>
          </el-form-item>
          <el-form-item v-if="store.upgradeLoading">
            <el-text type="warning">{{ $t('UPGRADE_TIPS') }}</el-text>
          </el-form-item>
          <el-form-item v-if="(state.process?.action ?? -1) >= 0">
            <div style="height: 180px; overflow: auto; width: 100%" ref="infoRef">
              <div type="info" v-for="(info, i) in state.processInfo" :key="i">{{ info }}</div>
            </div>
          </el-form-item>
        </template>
      </el-form>
      <template #footer>
        <el-button @click="state.upgradeDialog = false" :loading="store.upgradeLoading">{{ $t('CLOSE') }}</el-button>
        <el-button v-if="!store.inDocker && !store.dev" type="primary" :loading="store.upgradeLoading" @click="upgrade">
          {{ $t('SUBMIT_BTN') }}
        </el-button>
      </template>
    </el-dialog>
    <el-dialog
      v-model="state.upgradeSuccessDialog"
      :close-on-click-modal="false"
      :close-on-press-escape="false"
      :show-close="false"
      :title="$t('UPGRADE_OR_RESET')"
      width="600px"
      append-to-body
      destroy-on-close>
      <el-result icon="success" title="Success Tip" sub-title="Please follow the instructions">
        <template #sub-title>
          <div>
            <span>{{ $t('SYS_VER') }}: {{ formatVerTitle() }}</span>
          </div>
        </template>
        <template #title>
          <div>
            <el-countdown
              :value="state.reloadTime"
              format="ss"
              @finish="reloadPage"
              :prefix="$t('UPGRADE_SUCCESS_PREFIX_TIP')"
              :suffix="$t('UPGRADE_SUCCESS_SUBFIX_TIP')" />
          </div>
        </template>
      </el-result>
      <template #footer>
        <el-button type="primary" @click="reloadPage">{{ $t('REFRESH_BTN') }}</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { useBasicStore } from '@/stores';
import { computed, nextTick, onMounted, onUnmounted, reactive, ref } from 'vue';
import { DOCS_URL } from '@/common/CommonConst';
import type { UploadInstance, UploadUserFile } from 'element-plus';
import CommonNotice from '@/common/CommonNotice';
import { WsManager } from '@/common/WsManager';
import { MSG_EVENT } from '@/common/EventConst';
import type { MsgData } from '@/types';
import CommonUtils from '@/common/CommonUtils';
import Request from '@/common/Request';
import UpgradeService from '@/services/UpgradeService';
import type { ReleaseInfo, ReleaseSource } from '@/types';

type UpgradeProgress = {
  host: string;
  action: number;
  msg: string;
};

const store = useBasicStore();
const state = reactive({
  dialog: false,
  upgradeDialog: false,
  cliDownloadUrl: `${window.location.protocol}//${window.location.host}/api/jarboot/public/serverRuntime/client-tools.zip`,
  upgradeForm: {
    upgradePackage: 0,
    /** 在线升级的下载源：auto（Gitee 优先）/ gitee / github */
    source: 'auto',
    url: '',
    file: [] as UploadUserFile[],
  },
  /** 检查更新结果（null 表示尚未检查或检查失败） */
  release: null as ReleaseInfo | null,
  checking: false,
  /** 有新版本时升级按钮右上角显示红点 */
  hasNewVersion: false,
  process: {} as UpgradeProgress,
  processInfo: [] as string[],
  upgradeSuccessDialog: false,
  reloadTime: Date.now(),
});
const infoRef = ref<HTMLDivElement>();

const dockerUpgradeHelp = `# git clone https://gitee.com/majz0908/jarboot.git #  from gitee clone
# git clone https://github.com/majianzheng/jarboot.git  # from github
cd jarboot
git pull
# 编译打包项目，build and package，jdk17+、maven、nodejs16+
mvn clean install -P prod
cd docker
sudo bash docker_image_build.sh
docker save jarboot:latest -o ./jarboot.img  # save jarboot docker image.
scp jarboot.img root@x.x.x.x:/xxx/  # upload docker image to product env.
# 生产环境，product env
docker load -i jarboot.img
sudo bash init_docker_dir.sh
# vi .env  # modify default username：jarboot password：jarboot
sudo docker compose up -d
# sudo docker compose -f docker-compose-standalone.yml up -d
`;

const uploadRef = ref<UploadInstance>();

function getApiUrl(): string {
  if (store.dev) {
    return `${window.location.protocol}//${window.location.hostname}:9899/index.html`;
  }
  return `${window.location.protocol}//${window.location.host}/api-doc/index.html`;
}

function clearForm() {
  state.upgradeForm.url = '';
  state.upgradeForm.file = [];
  state.processInfo = [];
  state.process = {} as UpgradeProgress;
}

const SOURCE_LABELS: Record<string, string> = { gitee: 'Gitee', github: 'GitHub' };

function sourceLabel(source?: string | null) {
  return SOURCE_LABELS[source || ''] || source || '-';
}

/** 首选来源（Gitee 优先）的发布信息，用于发布说明链接 */
const preferredRelease = computed<ReleaseSource | null>(() => {
  const info = state.release;
  if (!info?.sources?.length) {
    return null;
  }
  return info.sources.find(s => s.ok && s.source === info.source) || info.sources.find(s => s.ok) || null;
});

/** 在线升级将要下载的安装包名：按所选来源取，auto 时取首选来源 */
const onlineAssetName = computed(() => {
  const info = state.release;
  if (!info?.sources?.length) {
    return 'jarboot-bin-v*.zip';
  }
  const pick =
    state.upgradeForm.source === 'auto' ? preferredRelease.value : info.sources.find(s => s.ok && s.source === state.upgradeForm.source) || null;
  return pick?.assetName || `jarboot-bin-v${info.latestVersion || '*'}.zip`;
});

function formatSize(size: number) {
  if (size < 1024 * 1024) {
    return `${(size / 1024).toFixed(0)} KB`;
  }
  return `${(size / 1024 / 1024).toFixed(1)} MB`;
}

/**
 * 检查更新：后端同时查询 Gitee 与 GitHub（各 5 秒连接超时，结果缓存 5 分钟），不会卡住界面
 */
async function checkUpdate(force = false) {
  if (state.checking) {
    return;
  }
  state.checking = true;
  try {
    const info = await UpgradeService.checkLatest(force);
    state.release = info ?? null;
    state.hasNewVersion = !!info?.hasNewVersion;
  } catch {
    state.release = null;
    state.hasNewVersion = false;
  } finally {
    state.checking = false;
  }
}

function openUpgradeDialog() {
  state.upgradeDialog = true;
  // 打开时还没检查过（或上次检查失败）就自动查一次；dev（源码 / IDE 启动）不支持升级，不查
  if (!state.release && !state.checking && !store.dev) {
    checkUpdate(false);
  }
}

function formatVerTitle() {
  const mode = store.host ? CommonUtils.translate('CLUSTER_MODE') : CommonUtils.translate('STANDALONE');
  const inDocker = store.inDocker ? '(Docker)' : '';
  const dev = store.dev ? '(Dev)' : '';
  return `v${store.version} - ${mode} ${inDocker} ${dev}`.trim();
}

function upgrade() {
  if (0 === state.upgradeForm.upgradePackage) {
    if (!state.release) {
      CommonNotice.warn(CommonUtils.translate('CHECK_UPDATE'));
      checkUpdate(true);
      return;
    }
    WsManager.upgrading = true;
    store.upgradeLoading = true;
    const version = state.release.latestVersion || undefined;
    UpgradeService.upgradeOnline(state.upgradeForm.source, version).catch(() => {
      // 失败提示由请求拦截器统一下发；恢复按钮状态
      store.upgradeLoading = false;
      WsManager.upgrading = false;
    });
  } else if (2 === state.upgradeForm.upgradePackage) {
    if (state.upgradeForm.file.length < 1) {
      CommonNotice.warn(CommonUtils.translate('SELECT_UPGRADE_PACKAGE'));
      return;
    }
    WsManager.upgrading = true;
    store.upgradeLoading = true;
    uploadRef.value?.submit();
  } else {
    if (state.upgradeForm.url?.length == 0) {
      CommonNotice.warn(CommonUtils.translate('INPUT_UPGRADE_PACKAGE_URL'));
      return;
    }
    WsManager.upgrading = true;
    store.upgradeLoading = true;
    const params = new FormData();
    params.append('url', state.upgradeForm.url);
    Request.post('/api/jarboot/upgrade/url', params);
  }
}

function upgradeProgress(data: MsgData) {
  const progress = JSON.parse(data.body) as UpgradeProgress;
  state.process = progress;
  state.processInfo.push(`${formatAction()}: ${progress.msg}`);
  nextTick(() => {
    if (infoRef.value) {
      infoRef.value.scrollTop = infoRef.value.scrollHeight;
    }
  });
  if (progress.action < 0) {
    console.error('升级失败:', progress.msg);
    store.upgradeLoading = false;
    WsManager.upgrading = false;
    clearForm();
    CommonNotice.error(progress.msg);
    return;
  }
  if (!store.upgradeLoading) {
    CommonNotice.success(CommonUtils.translate('UPGRADE_TIPS'));
    WsManager.upgrading = true;
    store.upgradeLoading = true;
  }
}

function formatAction() {
  // 0 文件解压�?1 文件检�?2 开始升�?-1 升级失败
  let act: string;
  switch (state.process.action) {
    case 0:
      act = '初始化安装包';
      break;
    case 1:
      act = '文件检验';
      break;
    case 2:
      act = '开始升级';
      break;
    default:
      act = '升级失败';
      break;
  }
  const node = state.process.host ? `[${state.process.host}] ` : '';
  return node + act;
}

async function reconnectHandler() {
  console.info('reconnected success! upgrade finished.');
  if (store.upgradeLoading || state.process?.action >= 0) {
    console.info('升级完成，系统重新连接成功！');
    store.upgradeLoading = false;
    state.upgradeDialog = false;
    WsManager.upgrading = false;
    await store.init();
    state.reloadTime = Date.now() + 10000;
    state.release = null;
    state.hasNewVersion = false;
    state.upgradeSuccessDialog = true;
  }
}

function reloadPage() {
  state.upgradeSuccessDialog = false;
  window.location.reload();
}

onMounted(() => {
  WsManager.addMessageHandler(MSG_EVENT.UPGRADE_PROGRESS, upgradeProgress);
  WsManager.addReconnectSuccessHandler('upgrade', reconnectHandler);
  // 静默检查一次新版本：有新版本时升级按钮上显示红点，不打扰用户；docker 走镜像升级、dev 是源码启动，都不检查
  if (!store.inDocker && !store.dev) {
    checkUpdate(false);
  }
});

onUnmounted(() => {
  WsManager.removeMessageHandler(MSG_EVENT.UPGRADE_PROGRESS);
  WsManager.removeReconnectSuccessHandler('upgrade');
});
</script>

<style lang="less">
.upgrade-uploader {
  .el-upload-dragger {
    padding: 10px 50px;
  }
}
</style>
<style scoped>
.version-title {
  color: var(--el-text-color-regular);
  display: inline-block;
  font-size: var(--el-font-size-small);
}
.ver-upgrade-badge {
  display: inline-flex;
  align-items: center;
  margin-right: 12px;
}
.ver-check {
  display: flex;
  flex-direction: column;
  gap: 6px;
  width: 100%;
}
.ver-check-line {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
}
.ver-sources {
  display: flex;
  flex-direction: column;
  gap: 3px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
.ver-source {
  display: inline-flex;
  align-items: center;
  gap: 6px;

  i {
    width: 7px;
    height: 7px;
    border-radius: 50%;
    background: var(--el-text-color-placeholder);
  }

  &.ok i {
    background: var(--el-color-success);
  }

  &.bad i {
    background: var(--el-color-danger);
  }
}
.ver-source-asset {
  color: var(--el-text-color-placeholder);
}
.ver-source-err {
  color: var(--el-color-danger);
}
</style>
