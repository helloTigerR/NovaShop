# =============================================================================
# NovaShop 一键编排 Makefile（docs/08 §3 契约）
# 用法：make <target> MODE=compose PROFILE=core
# =============================================================================
MODE    ?= compose
PROFILE ?= core
SVC     ?=
CONFIRM ?= no
WAIT_TIMEOUT ?= 600

COMPOSE_FILE := deploy/compose/docker-compose.yml
COMPOSE_ENV  := deploy/compose/.env
# 显式 --env-file，保证 ${PG_PASSWORD} 等插值不依赖当前工作目录（compose 默认按 CWD 找 .env）
DC := docker compose --env-file $(COMPOSE_ENV) -f $(COMPOSE_FILE) --profile $(PROFILE)

.PHONY: help bootstrap build up down reset verify e2e logs port-forward chaos check-env check-docker check-ports

help:
	@echo "NovaShop Makefile (MODE=$(MODE) PROFILE=$(PROFILE))"
	@echo "  make bootstrap              检查 docker/版本/资源/端口占用"
	@echo "  make build                  构建业务镜像"
	@echo "  make up  PROFILE=core       构建并启动，等待就绪"
	@echo "  make verify MODE=compose    五级状态校验（L1-L3）"
	@echo "  make e2e   MODE=compose     端到端用例（骨架阶段未实现）"
	@echo "  make logs  SVC=order        聚合日志"
	@echo "  make down                   停止并保留数据卷"
	@echo "  make reset CONFIRM=yes      停止并删除数据卷（危险）"

check-docker:
	@command -v docker >/dev/null 2>&1 || { echo "[bootstrap] docker 未安装，请先安装 Docker Desktop"; exit 10; }
	@docker compose version >/dev/null 2>&1 || { echo "[bootstrap] docker compose v2 不可用"; exit 10; }
	@docker info >/dev/null 2>&1 || { echo "[bootstrap] docker daemon 未运行，请启动 Docker Desktop"; exit 10; }
	@echo "[bootstrap] docker OK: $$(docker --version)"

check-ports:
	@# core/full profile 仅将 nginx:80 映射到宿主（docs/08 §4.2），PG/Redis/Kafka/Nacos/APISIX
	@# 端口均在 compose 内网，不占用宿主端口；故只校验 80，避免本地 Redis/PG 误报阻塞。
	@# 若 80 已被本项目 nginx 占用（重复 make up 场景），放行。
	@# 必须限定 -sTCP:LISTEN：否则本机进程到远程 80 的出站连接（如浏览器/IM 客户端）
	@# 也会被 lsof 匹配，造成"端口被占用"误报。
	@if docker ps --format '{{.Names}}' 2>/dev/null | grep -q '^novashop-dev-nginx-1$$'; then \
	  echo "[bootstrap] 端口 80 由本项目 nginx 占用（重启场景），跳过检查"; \
	elif lsof -nP -iTCP:80 -sTCP:LISTEN >/dev/null 2>&1; then \
	  echo "[bootstrap] 端口 80 被其它进程占用，请释放后重试"; exit 10; \
	else \
	  echo "[bootstrap] 宿主端口 80 空闲"; \
	fi

check-env:
	@test -f deploy/compose/.env || { echo "[env] 缺少 deploy/compose/.env，请先执行: cp deploy/compose/.env.example deploy/compose/.env 并填入密钥"; exit 10; }

bootstrap: check-docker check-ports check-env
	@echo "[bootstrap] 环境检查通过"

build: check-docker check-env
	$(DC) build

up: check-docker check-env check-ports
	$(DC) up -d --build
	@bash scripts/wait-ready.sh $(PROFILE) $(WAIT_TIMEOUT)

down: check-docker
	$(DC) down

reset: check-docker
	@if [ "$(CONFIRM)" != "yes" ]; then echo "[reset] 危险操作：将删除全部数据卷。确认请加 CONFIRM=yes"; exit 1; fi
	$(DC) down -v

verify: check-docker
	@bash scripts/verify.sh $(MODE) $(PROFILE)

e2e: check-docker
	@bash scripts/e2e.sh $(MODE) $(PROFILE)

logs: check-docker
	$(DC) logs -f --tail=100 $(SVC)

port-forward:
	@echo "[port-forward] 仅 Minikube 模式可用（docs/08 §5），当前 MODE=$(MODE) 跳过"

chaos:
	@echo "[chaos] 仅 Minikube 模式可用（docs/08 §8），当前 MODE=$(MODE) 跳过"
