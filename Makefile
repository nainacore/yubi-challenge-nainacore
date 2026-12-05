.PHONY: run test docker-run

test:
	mvn test

run:
	mvn -q clean package -DskipTests && java -jar target/adversarial-market-maker-1.0.0.jar

docker-run:
	docker build -t yubi-mm-agent . && docker run --rm yubi-mm-agent
