# Naming Conventions

## Package Names

| Package | Convention | Examples |
|---|---|---|
| Features | lowercase, single word or underscore | `auth`, `chat`, `file_management` |
| Layers | lowercase, single word | `domain`, `data`, `presentation`, `database` |
| Sub-packages | lowercase, single word | `models`, `dto`, `mappers`, `di`, `navigation` |
| Screen packages | snake_case matching screen name | `login`, `chat_detail`, `create_chat`, `file_preview` |

## File Names (PascalCase)

### Domain

| Type | Pattern | Examples |
|---|---|---|
| Service interface | `<Name>Service.kt` | `AuthService.kt`, `FileService.kt` |
| Repository interface | `<Name>Repository.kt` | `ChatRepository.kt`, `FileRepository.kt` |
| Domain model | `<Name>.kt` | `User.kt`, `File.kt`, `Folder.kt`, `AuthToken.kt` |
| Use case | `<Verb><Noun>UseCase.kt` | `UploadFileUseCase.kt`, `ValidateEmailUseCase.kt` |
| Validator | `<Name>Validator.kt` | `EmailValidator.kt`, `PasswordValidator.kt` |

### Data

| Type | Pattern | Examples |
|---|---|---|
| Ktor implementation | `Ktor<Name>Service.kt` | `KtorAuthService.kt`, `KtorFileService.kt` |
| Repository implementation | `<Name>RepositoryImpl.kt` | `ChatRepositoryImpl.kt` |
| Request DTO | `<Name>RequestDto.kt` | `LoginRequestDto.kt`, `UploadRequestDto.kt` |
| Response DTO | `<Name>ResponseDto.kt` | `LoginResponseDto.kt`, `FileListResponseDto.kt` |
| General DTO | `<Name>Dto.kt` | `FileDto.kt`, `UserDto.kt` |
| Mapper | `<Name>Mappers.kt` | `AuthMappers.kt`, `FileMappers.kt` |
| DI module | `<Name>DataModule.kt` | `AuthDataModule.kt`, `FileDataModule.kt` |

### Presentation

| Type | Pattern | Examples |
|---|---|---|
| Screen composable | `<Name>Screen.kt` | `LoginScreen.kt`, `ChatDetailScreen.kt` |
| ViewModel | `<Name>ViewModel.kt` | `LoginViewModel.kt`, `ChatDetailViewModel.kt` |
| State | `<Name>State.kt` | `LoginState.kt`, `ChatDetailState.kt` |
| Action | `<Name>Action.kt` | `LoginAction.kt`, `ChatDetailAction.kt` |
| Event | `<Name>Event.kt` | `LoginEvent.kt`, `ChatDetailEvent.kt` |
| UI model | `<Name>UiModel.kt` | `FileUiModel.kt`, `ChatMessageUiModel.kt` |
| Navigation routes | `<Feature>GraphRoutes.kt` | `AuthGraphRoutes.kt`, `ChatGraphRoutes.kt` |
| Navigation graph | `<Feature>Graph.kt` | `AuthGraph.kt`, `ChatGraph.kt` |
| DI module | `<Name>PresentationModule.kt` | `AuthPresentationModule.kt` |

### Database

| Type | Pattern | Examples |
|---|---|---|
| Entity | `<Name>Entity.kt` | `UserEntity.kt`, `FileEntity.kt` |
| DAO | `<Name>Dao.kt` | `UserDao.kt`, `FileDao.kt` |
| DI module | `<Name>DatabaseModule.kt` | `ChatDatabaseModule.kt` |

## Koin Registration Conventions

| Layer | Registration | Example |
|---|---|---|
| Data services | `singleOf(::Impl) bind Interface::class` | `singleOf(::KtorAuthService) bind AuthService::class` |
| Repositories | `singleOf(::Impl) bind Interface::class` | `singleOf(::ChatRepositoryImpl) bind ChatRepository::class` |
| ViewModels | `viewModelOf(::ViewModel)` | `viewModelOf(::LoginViewModel)` |
| DAOs | `single { get<AppDatabase>().myDao() }` | `single { get<AppDatabase>().userDao() }` |
| Platform | `expect val platformModule: Module` | See `kmp-platform-specific` skill |

## Compose Conventions

| Pattern | Convention |
|---|---|
| Screen composable split | `<Name>ScreenRoot` (stateful) + `<Name>Screen` (stateless) |
| State collection | `collectAsStateWithLifecycle` (NOT `collectAsState`) |
| ViewModel retrieval | `koinViewModel()` from `org.koin.compose.viewmodel` |
| Text input | `TextFieldState` (NOT `value`/`onValueChange`) |
| Strings | `UiText.Resource(Res.string.xxx)` for user-facing, `UiText.DynamicString` for server |
| Navigation routes | `@Serializable sealed interface` |

## Mapper Conventions

- DTO to domain: `fun <Dto>.toDomain(): <Model>`
- Domain to DTO: `fun <Model>.toDto(): <Dto>`
- Entity to domain: `fun <Entity>.toDomain(): <Model>`
- Domain to entity: `fun <Model>.toEntity(): <Entity>`
- Domain to UI model: `fun <Model>.toUiModel(): <UiModel>`

All mappers live as **extension functions** in a `mappers/` package inside the relevant layer.
