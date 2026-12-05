FROM alpine:3.22 AS branch-plugin

# Checksums from the immutable 26.11.0 GitHub release assets.
ADD --checksum=sha256:5f56fa2a94d0a1de7d1d7aee0a8b5451d2ce3d41a8eaa0611003c6e889049e40 \
    https://github.com/mc1arke/sonarqube-community-branch-plugin/releases/download/26.11.0/sonarqube-community-branch-plugin-26.11.0.jar /plugin.jar
ADD --checksum=sha256:41cdf93de9ddc94cc55a047229f7c462f75cdf1afadee5b2aaf98b906eba0dee \
    https://github.com/mc1arke/sonarqube-community-branch-plugin/releases/download/26.11.0/sonarqube-webapp.zip /webapp.zip
RUN mkdir /webapp && unzip -q /webapp.zip -d /webapp

FROM sonarqube:26.11.0.134175-community

COPY --from=branch-plugin --chown=sonarqube:root /plugin.jar /opt/sonarqube/extensions/plugins/sonarqube-community-branch-plugin-26.11.0.jar
RUN chmod -R 770 /opt/sonarqube/web && rm -rf /opt/sonarqube/web/*
COPY --from=branch-plugin --chown=sonarqube:root /webapp/ /opt/sonarqube/web/
RUN chmod -R 550 /opt/sonarqube/web

ENV SONAR_WEB_JAVAADDITIONALOPTS="-javaagent:/opt/sonarqube/extensions/plugins/sonarqube-community-branch-plugin-26.11.0.jar=web" \
    SONAR_CE_JAVAADDITIONALOPTS="-javaagent:/opt/sonarqube/extensions/plugins/sonarqube-community-branch-plugin-26.11.0.jar=ce"
