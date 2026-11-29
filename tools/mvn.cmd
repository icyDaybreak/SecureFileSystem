@echo off
rem Project-local Maven wrapper: fixes JAVA_HOME and the local repository.
rem P7: activates the sandbox profile (Surefire in the Maven JVM). When .tools
rem is absent (clean machine or the delivered zip), fall back to system java/mvn.
setlocal
set "ROOT=%~dp0.."
if exist "%ROOT%\.tools\jdk-21\bin\java.exe" set "JAVA_HOME=%ROOT%\.tools\jdk-21"
if exist "%ROOT%\.tools\apache-maven-3.9.16\bin\mvn.cmd" (
  set "MAVEN_HOME=%ROOT%\.tools\apache-maven-3.9.16"
  set "MAVEN_OPTS=-Dmaven.repo.local=%ROOT%\.m2repo -Xmx1g -Dfile.encoding=UTF-8"
  "%MAVEN_HOME%\bin\mvn.cmd" -Psandbox %*
) else (
  mvn -Psandbox %*
)
