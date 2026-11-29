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
DC := docker compose -f $(COMPOSE_FILE) --profile $(PROFILE)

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
	@for p in 80 5432 6379 9092 8848 9080 3000; do \
	  if lsof -ti tcp:$$p >/dev/null 2>&1; then echo "[bootstrap] 端口 $$p 被占用，请释放后重试"; exit 10; fi; \
	done; echo "[bootstrap] 端口 80/5432/6379/9092/8848/9080/3000 均空闲"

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
