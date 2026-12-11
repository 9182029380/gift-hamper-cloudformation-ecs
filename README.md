# Christmas Gift Hamper - build and deploy guide (Windows + IntelliJ)

## How it works

    Browser -> Load balancer (port 80) -> ECS Fargate (Spring Boot, 8080) -> RDS MySQL (private)
                                              ^
                                  image pulled from Docker Hub

An employee enters Employee ID + work email, picks one of three hampers, and the choice is final:
`gift_selection.employee_id` is the primary key, so MySQL rejects a second insert.

## Project layout

    gift-hamper/
      pom.xml, Dockerfile, docker-compose.yml, employees.csv (sample data)
      cloudformation/gift-hamper.yaml        all AWS resources
      src/main/java/com/company/gifthamper/  application + 2 controllers
      src/main/resources/                    properties, schema.sql, data.sql, static/index.html

Tables: `employee`, `hamper`, `gift_selection`. They are created automatically at startup,
both locally and on AWS. You do not create anything by hand in MySQL.

## Step 1 - Install on the laptop

1. IntelliJ IDEA (Community edition is enough).
2. Docker Desktop (accept the WSL 2 option, restart, wait until it says "Engine running").
3. A Docker Hub account (hub.docker.com).
4. An AWS account that can create VPC, RDS, ECS, IAM, load balancer and Secrets Manager resources.

Maven does not need to be installed: the Dockerfile builds the jar inside Docker.

## Step 2 - Open the project in IntelliJ

1. Unzip gift-hamper.zip.
2. IntelliJ -> File -> Open -> select the `gift-hamper` folder -> Trust project.
3. Wait for the Maven import. Set File -> Project Structure -> SDK to Java 21
   ("Download JDK" if it is not listed).

## Step 3 - Run and test locally

Open the IntelliJ Terminal (PowerShell) in the project folder:

    docker compose up --build

When the log shows "Started GiftHamperApplication", open a second terminal and load the sample employees:

    curl.exe -X POST http://localhost:8080/api/admin/employees -H "X-Admin-Token: local-admin-token" -H "Content-Type: text/plain" --data-binary "@employees.csv"

Open http://localhost:8080 and log in with EMP001 / asha@example.com. Choose a hamper, reload,
log in again: the other choices must be disabled.

Look inside the table:

    docker compose exec mysql mysql -ugiftadmin -plocalpass123 giftdb -e "SELECT * FROM gift_selection"

Stop with `docker compose down`.

## Step 4 - Push the image to Docker Hub

On Docker Hub create a repository named `gift-hamper`. Then (replace YOURNAME):

    docker login
    docker build --platform linux/amd64 -t YOURNAME/gift-hamper:1.0 .
    docker push YOURNAME/gift-hamper:1.0

The image holds no employee data and no AWS passwords, but a public repository does expose your code.
For a private repository, create a Docker Hub access token (read-only) and enter your username and
the token in the two DockerHub fields in Step 5.

## Step 5 - Create everything with CloudFormation

1. Sign in to the AWS console and pick a region, for example Asia Pacific (Mumbai) ap-south-1.
2. CloudFormation -> Create stack -> With new resources.
3. Upload a template file -> `cloudformation/gift-hamper.yaml` -> Next.
4. Stack name: `gift-hamper`. Parameters:

   | Parameter      | Value |
   |----------------|-------|
   | DockerImage    | YOURNAME/gift-hamper:1.0 |
   | AdminToken     | a long password of your own (12+ characters) |
   | AllowedCidr    | office public IP followed by /32, or 0.0.0.0/0 for anyone |
   | DesiredCount   | 1 |
   | DockerHub...   | leave empty for a public repository |

5. Next -> Next -> tick "I acknowledge that AWS CloudFormation might create IAM resources" -> Submit.
6. Wait for CREATE_COMPLETE (usually around 10-15 minutes, mostly the database).
7. Open the Outputs tab and copy ApplicationUrl.

This one template creates the network, the MySQL database, its password (in Secrets Manager),
the ECS cluster and service, the load balancer and logging.

## Step 6 - Load the real employees

Make a CSV with the same columns as `employees.csv` (employeeId,name,email; no commas inside names), then:

    curl.exe -X POST http://YOUR-ALB-URL/api/admin/employees -H "X-Admin-Token: YOUR-ADMIN-TOKEN" -H "Content-Type: text/plain" --data-binary "@real-employees.csv"

Share ApplicationUrl with employees. Running the import again updates names and emails.

## Step 7 - HR downloads the choices

    curl.exe http://YOUR-ALB-URL/api/admin/selections -H "X-Admin-Token: YOUR-ADMIN-TOKEN" -o selections.csv

Open `selections.csv` in Excel. Employees who have not chosen have an empty hamper column.

## Releasing a code change

    docker build --platform linux/amd64 -t YOURNAME/gift-hamper:1.1 .
    docker push YOURNAME/gift-hamper:1.1

CloudFormation -> your stack -> Update -> Use existing template -> change DockerImage to `:1.1`.
Always use a new tag. Data in MySQL is kept.

## Troubleshooting

| Symptom | Where to look |
|---|---|
| Stack stuck on the ECS Service | ECS -> cluster -> service -> Events and stopped tasks; CloudWatch log group from Outputs |
| CannotPullContainerError | Image name or tag wrong, or private repository without credentials |
| exec format error | Image built for ARM; rebuild with `--platform linux/amd64` |
| Stack rolled back | CloudFormation Events tab: the first failed resource has the reason. Delete the stack, fix, create again |
| Page does not open | Use http, not https; check AllowedCidr matches your public IP |
| Local port 8080 busy | Change `"8080:8080"` to `"8081:8080"` in docker-compose.yml and use port 8081 |

## Before real use

- **HTTPS:** the template serves plain HTTP, so emails and the admin token travel unencrypted.
  For a real rollout add a domain, an ACM certificate and an HTTPS listener on the load balancer.
- **Login:** Employee ID + email is a light check; a colleague who knows both could choose for someone.
  Use company single sign-on or emailed one-time codes if that matters.

## Cost and clean-up

The load balancer, Fargate task, RDS instance, public IP addresses and secrets are billed while they exist.
After the Christmas exercise: download the CSV, then CloudFormation -> select the stack -> Delete.
A final database snapshot is kept on purpose (RDS -> Snapshots); delete it when no longer needed.
