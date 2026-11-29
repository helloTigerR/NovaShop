# 初始化 Job 镜像：基于 bitnami/kafka（带 kafka 命令行）+ 安装 postgresql-client。
# 仅用于一次性建库/建 topic，不常驻。
FROM bitnami/kafka:3.7.0

USER root

# bitnami 镜像提供 install_packages
RUN install_packages postgresql-client

COPY init/01-create-databases.sql /init/01-create-databases.sql
COPY init/02-create-topics.sh      /init/02-create-topics.sh
COPY init/entrypoint.sh            /init/entrypoint.sh

RUN chmod +x /init/02-create-topics.sh /init/entrypoint.sh

ENTRYPOINT ["/init/entrypoint.sh"]
