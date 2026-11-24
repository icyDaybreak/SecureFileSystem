@echo off
rem Project-local Maven wrapper: fixes JAVA_HOME and the local repository.
setlocal
set "ROOT=%~dp0.."
set "JAVA_HOME=%ROOT%\.tools\jdk-21"
set "MAVEN_HOME=%ROOT%\.tools\apache-maven-3.9.16"
set "MAVEN_OPTS=-Dmaven.repo.local=%ROOT%\.m2repo -Xmx1g -Dfile.encoding=UTF-8"
"%MAVEN_HOME%\bin\mvn.cmd" %*
