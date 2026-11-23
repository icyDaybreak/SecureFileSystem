@echo off
rem 工程内 Maven 包装：固定 JAVA_HOME / 本地仓库，避免依赖系统环境
setlocal
set "ROOT=%~dp0.."
set "JAVA_HOME=%ROOT%\.tools\jdk-21"
set "MAVEN_HOME=%ROOT%\.tools\apache-maven-3.9.16"
set "MAVEN_OPTS=-Dmaven.repo.local=%ROOT%\.m2repo -Xmx1g -Dfile.encoding=UTF-8"
"%MAVEN_HOME%\bin\mvn.cmd" %*
